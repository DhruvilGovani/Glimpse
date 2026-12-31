package com.glimpse.files.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.glimpse.files.data.AudioTrackDetails
import com.glimpse.files.data.EditableAudioMetadata
import com.glimpse.files.data.FileItem
import com.glimpse.files.data.LyricLine
import com.glimpse.files.data.LyricsRomanizer
import com.glimpse.files.data.ParsedLyrics
import com.glimpse.files.data.RepeatMode
import com.glimpse.files.data.RomanizeMode
import kotlin.math.roundToInt

internal data class AlbumPlayerPalette(
    val baseBg: Color,
    val meshColor1: Color,
    val meshColor2: Color,
    val meshColor3: Color,
    val meshColor4: Color,
    val playButtonFill: Color,
    val playButtonIcon: Color,
    val skipButtonTint: Color,
    val accentDot: Color,
    val cardTint: Color
)

private data class AlbumHuePeak(
    val hue: Float,
    val sat: Float,
    val value: Float
)

private fun hueDistance(h1: Float, h2: Float): Float {
    val diff = kotlin.math.abs(((h1 - h2) % 360f + 360f) % 360f)
    return if (diff > 180f) 360f - diff else diff
}

internal fun extractAlbumPalette(bitmap: Bitmap?, fallbackHue: Float): AlbumPlayerPalette {
    if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
        val h = ((fallbackHue % 360f) + 360f) % 360f
        return AlbumPlayerPalette(
            baseBg = Color.hsv(h, 0.42f, 0.08f),
            meshColor1 = Color.hsv((h + 344f) % 360f, 0.80f, 0.36f),
            meshColor2 = Color.hsv(h, 0.88f, 0.66f),
            meshColor3 = Color.hsv((h + 24f) % 360f, 0.84f, 0.52f),
            meshColor4 = Color.hsv((h + 210f) % 360f, 0.66f, 0.38f),
            playButtonFill = Color.hsv(h, 0.14f, 0.92f),
            playButtonIcon = Color(0xFF151618),
            skipButtonTint = Color.hsv(h, 0.08f, 0.90f),
            accentDot = Color.hsv(h, 0.88f, 0.96f),
            cardTint = Color.White.copy(alpha = 0.13f)
        )
    }

    val w = bitmap.width
    val h = bitmap.height
    val stepX = (w / 28).coerceAtLeast(1)
    val stepY = (h / 28).coerceAtLeast(1)

    // Accumulate weighted vibrant hue buckets so desaturated B&W halves don't turn colors muddy
    var sumR = 0.0
    var sumG = 0.0
    var sumB = 0.0
    var totalWeight = 0.0

    val bucketScore = DoubleArray(12)
    val bucketHueSum = DoubleArray(12)
    val bucketSatSum = DoubleArray(12)
    val bucketValSum = DoubleArray(12)
    val bucketWeight = DoubleArray(12)

    var bestSatR = 0.0
    var bestSatG = 0.0
    var bestSatB = 0.0
    var bestSatScore = -1.0

    val hsv = FloatArray(3)
    var y = 0
    while (y < h) {
        val posWeight = if (y > h * 0.45f) 1.5 else 1.0
        var x = 0
        while (x < w) {
            val px = bitmap.getPixel(x, y)
            val r = ((px shr 16) and 0xFF) / 255.0
            val g = ((px shr 8) and 0xFF) / 255.0
            val b = (px and 0xFF) / 255.0

            sumR += r * posWeight
            sumG += g * posWeight
            sumB += b * posWeight
            totalWeight += posWeight

            android.graphics.Color.colorToHSV(px, hsv)
            val satScore = hsv[1].toDouble() * (1.0 - kotlin.math.abs(hsv[2] - 0.54))
            if (satScore > bestSatScore) {
                bestSatScore = satScore
                bestSatR = r
                bestSatG = g
                bestSatB = b
            }
            // Only let genuinely chromatic pixels drive the glow buckets
            if (hsv[1] > 0.22f && hsv[2] > 0.15f) {
                val bIdx = ((hsv[0] / 30f).toInt()).coerceIn(0, 11)
                val satSq = hsv[1].toDouble() * hsv[1].toDouble()
                val wBucket = satSq * (0.45 + hsv[2].toDouble()) * posWeight
                bucketScore[bIdx] += wBucket
                bucketHueSum[bIdx] += hsv[0].toDouble() * wBucket
                bucketSatSum[bIdx] += hsv[1].toDouble() * wBucket
                bucketValSum[bIdx] += hsv[2].toDouble() * wBucket
                bucketWeight[bIdx] += wBucket
            }
            x += stepX
        }
        y += stepY
    }

    val avgR = if (totalWeight > 0) (sumR / totalWeight).toFloat() else 0.22f
    val avgG = if (totalWeight > 0) (sumG / totalWeight).toFloat() else 0.20f
    val avgB = if (totalWeight > 0) (sumB / totalWeight).toFloat() else 0.18f

    val avgHsv = FloatArray(3)
    android.graphics.Color.RGBToHSV(
        (avgR * 255f).roundToInt().coerceIn(0, 255),
        (avgG * 255f).roundToInt().coerceIn(0, 255),
        (avgB * 255f).roundToInt().coerceIn(0, 255),
        avgHsv
    )

    val domHue = avgHsv[0]
    val domSat = avgHsv[1]

    // Pick top distinct vibrant hues preserving true chromatic saturation instead of gray-diluted avg
    val rankedBuckets = (0 until 12)
        .filter { bucketWeight[it] > 0.0 }
        .sortedByDescending { bucketScore[it] }

    val peaks = ArrayList<AlbumHuePeak>()
    for (bIdx in rankedBuckets) {
        val wB = bucketWeight[bIdx]
        val hCand = (bucketHueSum[bIdx] / wB).toFloat()
        val sCand = (bucketSatSum[bIdx] / wB).toFloat()
        val vCand = (bucketValSum[bIdx] / wB).toFloat()
        if (peaks.none { hueDistance(it.hue, hCand) < 28f }) {
            peaks.add(AlbumHuePeak(hCand, sCand, vCand))
            if (peaks.size >= 3) break
        }
    }

    val p0 = peaks.getOrNull(0)
    val p1 = peaks.getOrNull(1)
    val p2 = peaks.getOrNull(2)

    val anchorHue = p0?.hue ?: domHue
    val isMonochrome = p0 == null && domSat < 0.14f

    // Deep smoky obsidian/espresso base that lets foreground controls and luminous glows pop
    val baseBg = if (isMonochrome) {
        Color.hsv(anchorHue, 0.06f, 0.07f)
    } else {
        Color.hsv(anchorHue, ((p0?.sat ?: domSat) * 0.52f).coerceIn(0.22f, 0.48f), 0.078f)
    }

    // Glowing luminous mesh stops matching the target look:
    // mesh2 = brightest signature corner glow (bottom-right)
    // mesh3 = secondary rich vibrant glow (mid-left)
    // mesh1 = deep ember under-tone (bottom-left)
    // mesh4 = balanced accent glow (mid-right)
    val mesh1 = if (isMonochrome) {
        Color.hsv(anchorHue, 0.08f, 0.24f)
    } else {
        val h1 = ((anchorHue - 12f + 360f) % 360f)
        val s1 = ((p0?.sat ?: domSat) * 1.12f).coerceIn(0.70f, 0.95f)
        Color.hsv(h1, s1, 0.36f)
    }

    val mesh2 = if (isMonochrome) {
        Color.hsv(anchorHue, 0.10f, 0.36f)
    } else {
        val h2 = p0?.hue ?: anchorHue
        val s2 = ((p0?.sat ?: domSat) * 1.18f).coerceIn(0.74f, 0.96f)
        val v2 = (0.52f + ((p0?.value ?: 0.5f) * 0.20f)).coerceIn(0.58f, 0.72f)
        Color.hsv(h2, s2, v2)
    }

    val mesh3 = if (isMonochrome) {
        Color.hsv(anchorHue, 0.09f, 0.30f)
    } else if (p1 != null) {
        Color.hsv(p1.hue, (p1.sat * 1.15f).coerceIn(0.68f, 0.94f), 0.52f)
    } else {
        val h3 = ((anchorHue + 18f) % 360f)
        Color.hsv(h3, ((p0?.sat ?: domSat) * 1.12f).coerceIn(0.70f, 0.92f), 0.48f)
    }

    val mesh4 = if (isMonochrome) {
        Color.hsv((anchorHue + 30f) % 360f, 0.08f, 0.26f)
    } else if (p2 != null) {
        Color.hsv(p2.hue, (p2.sat * 1.10f).coerceIn(0.60f, 0.90f), 0.42f)
    } else if (p1 != null) {
        Color.hsv(((p1.hue + 20f) % 360f), (p1.sat * 1.05f).coerceIn(0.58f, 0.88f), 0.38f)
    } else {
        Color.hsv(((anchorHue + 32f) % 360f), 0.64f, 0.36f)
    }

    val playFill = Color.hsv(anchorHue, (domSat * 0.22f).coerceIn(0.05f, 0.18f), 0.92f)
    val skipTint = Color.hsv(anchorHue, (domSat * 0.12f).coerceIn(0.03f, 0.12f), 0.90f)
    val accentColor = if (bestSatScore > 0.15) {
        Color(
            red = bestSatR.toFloat().coerceIn(0f, 1f),
            green = bestSatG.toFloat().coerceIn(0f, 1f),
            blue = bestSatB.toFloat().coerceIn(0f, 1f)
        )
    } else {
        Color.hsv(anchorHue, 0.82f, 0.94f)
    }

    return AlbumPlayerPalette(
        baseBg = baseBg,
        meshColor1 = mesh1,
        meshColor2 = mesh2,
        meshColor3 = mesh3,
        meshColor4 = mesh4,
        playButtonFill = playFill,
        playButtonIcon = Color(0xFF151618),
        skipButtonTint = skipTint,
        accentDot = accentColor,
        cardTint = Color.White.copy(alpha = 0.13f)
    )
}

@Composable
fun MusicPlayerOverlayScreen(
    item: FileItem,
    vm: GlimpseViewModel
) {
    val str = LocalAppStrings.current
    val activeItem = vm.currentAudioTrack ?: item
    val details = vm.currentAudioDetails
    val artwork = vm.currentAudioArt

    // 0 = Cover Art view (19311.png), 1 = Full Lyrics view (19312.png), 2 = Queue view
    var playerPage by remember { mutableIntStateOf(0) }
    var lyricsControlsOpen by remember { mutableStateOf(true) }
    LaunchedEffect(playerPage) {
        if (playerPage != 1) lyricsControlsOpen = true
    }
    var showMoreSheet by remember { mutableStateOf(false) }
    var showRomanizeSheet by remember { mutableStateOf(false) }
    var showSpeedPitchDialog by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showMetadataDialog by remember { mutableStateOf(false) }
    var showMetadataEditor by remember { mutableStateOf(false) }

    val lrcPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importLrcFromUri(uri)
        }
    }

    val rawPalette = remember(artwork, vm.settings.accentHue) {
        extractAlbumPalette(artwork, vm.settings.accentHue)
    }
    var prismMesh by remember { mutableStateOf<PrismArtworkMesh?>(null) }
    var prismFullBlur by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(artwork, activeItem.fullRelativePath) {
        if (artwork == null || artwork.isRecycled) {
            prismMesh = null
            prismFullBlur = null
        } else {
            val seed = activeItem.fullRelativePath.hashCode()
            val (nextMesh, nextBlur) = withContext(Dispatchers.Default) {
                buildPrismArtworkMesh(artwork, seed) to buildPrismFullArtworkBlur(artwork)
            }
            prismMesh = nextMesh
            prismFullBlur = nextBlur
        }
    }
    val baseBg by animateColorAsState(rawPalette.baseBg, tween(520), label = "baseBg")
    val mesh3 by animateColorAsState(rawPalette.meshColor3, tween(520), label = "mesh3")
    val playFill by animateColorAsState(rawPalette.playButtonFill, tween(450), label = "playFill")
    val skipTint by animateColorAsState(rawPalette.skipButtonTint, tween(450), label = "skipTint")
    val accentDot by animateColorAsState(rawPalette.accentDot, tween(450), label = "accentDot")

    val effectivePosMs = (vm.audioPositionMs + vm.lyricsOffsetMs).coerceAtLeast(0L)
    val lyrics = details?.lyrics
    val activeLineIndex = remember(lyrics, effectivePosMs) {
        if (lyrics == null || !lyrics.isSynced || lyrics.lines.isEmpty()) -1
        else {
            var idx = -1
            for (i in lyrics.lines.indices) {
                if (effectivePosMs >= lyrics.lines[i].startMs) idx = i else break
            }
            idx
        }
    }

    BackHandler(enabled = playerPage != 0) {
        playerPage = 0
    }

    val glassBrush = remember {
        Brush.linearGradient(listOf(Color(0x42FFFFFF), Color(0x1CFFFFFF)))
    }
    val glassBorder = Color(0x6EFFFFFF)

    var rawPullDownY by remember { mutableFloatStateOf(0f) }
    var isPullingDown by remember { mutableStateOf(false) }
    var isMinimizing by remember { mutableStateOf(false) }
    var playerSizePx by remember { mutableStateOf(IntSize.Zero) }
    val sheetOffsetAnim = remember { Animatable(0f) }
    val playerScope = rememberCoroutineScope()
    val playerDensity = LocalDensity.current
    val pullTriggerPx = with(playerDensity) { 92.dp.toPx() }
    val calmSheetEase = remember { CubicBezierEasing(0.32f, 0.72f, 0f, 1f) }
    val calmReturnEase = remember { CubicBezierEasing(0.22f, 1f, 0.36f, 1f) }
    val screenHFallbackPx = with(playerDensity) { 860.dp.toPx() }
    val fullH = (if (playerSizePx.height > 0) playerSizePx.height.toFloat() else screenHFallbackPx).coerceAtLeast(1f)
    val displayPullDownY = if (isMinimizing || !isPullingDown) sheetOffsetAnim.value else rawPullDownY
    val sheetProgress = (displayPullDownY / fullH).coerceIn(0f, 1f)
    val pullFraction = if (isMinimizing) {
        1f
    } else {
        (displayPullDownY / pullTriggerPx).coerceIn(0f, 1f)
    }

    val minimizeToMiniPlayer: () -> Unit = {
        if (!isMinimizing) {
            isMinimizing = true
            val startY = rawPullDownY.coerceAtLeast(0f)
            isPullingDown = false
            rawPullDownY = 0f
            playerScope.launch {
                sheetOffsetAnim.snapTo(startY)
                sheetOffsetAnim.animateTo(
                    targetValue = fullH * 1.02f,
                    animationSpec = tween(durationMillis = 320, easing = calmSheetEase)
                )
                vm.toggleBackgroundPlay(true)
                vm.popOverlay()
            }
        }
    }

    val snapSheetBack: () -> Unit = {
        val startY = rawPullDownY.coerceAtLeast(0f)
        isPullingDown = false
        rawPullDownY = 0f
        playerScope.launch {
            sheetOffsetAnim.snapTo(startY)
            sheetOffsetAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 260, easing = calmReturnEase)
            )
        }
    }

    val pullDownModifier = Modifier.pointerInput(Unit) {
        val triggerPx = 92.dp.toPx()
        val flingVelocityThresholdPx = 800.dp.toPx()
        val touchSlop = viewConfiguration.touchSlop
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var totalDx = 0f
            var totalDy = 0f
            var lastEventTimeMs = down.uptimeMillis
            var lastVelocityY = 0f
            var lockedDown = false
            var cancelled = false

            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                    ?: event.changes.firstOrNull()
                    ?: break
                if (!change.pressed) break
                if (change.isConsumed && !lockedDown) {
                    cancelled = true
                    break
                }
                val delta = change.position - change.previousPosition
                val dtMs = (change.uptimeMillis - lastEventTimeMs).coerceAtLeast(1L)
                lastVelocityY = (delta.y / dtMs.toFloat()) * 1000f
                lastEventTimeMs = change.uptimeMillis
                totalDx += delta.x
                totalDy += delta.y

                if (!lockedDown) {
                    if (kotlin.math.abs(totalDx) > touchSlop && kotlin.math.abs(totalDx) >= kotlin.math.abs(totalDy)) {
                        cancelled = true
                        break
                    }
                    if (totalDy < -touchSlop) {
                        cancelled = true
                        break
                    }
                    if (totalDy > touchSlop && totalDy > kotlin.math.abs(totalDx) * 1.25f) {
                        lockedDown = true
                        isPullingDown = true
                    }
                }
                if (lockedDown) {
                    change.consume()
                    rawPullDownY = totalDy.coerceAtLeast(0f)
                }
            }

            if (lockedDown) {
                val shouldMinimize = !cancelled && !isMinimizing &&
                    (totalDy >= triggerPx || (totalDy > triggerPx * 0.40f && lastVelocityY >= flingVelocityThresholdPx))
                if (shouldMinimize) {
                    minimizeToMiniPlayer()
                } else {
                    snapSheetBack()
                }
            }
        }
    }

    val p = LocalGlimpsePalette.current
    val hasPlayerSheetOpen = showMoreSheet || showRomanizeSheet
    val playerBackdrop = rememberLiquidBackdropState(enablePreBlur = false)

    MusicPlayerFontScope {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { playerSizePx = it }
            .background(
                if (displayPullDownY > 0.5f) Color.Black.copy(alpha = (0.46f * (1f - sheetProgress)).coerceIn(0f, 0.46f))
                else Color.Transparent
            )
    ) {
        // Live Music Player Layer (Apple Music-style calm glass sheet slide-down)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val y = displayPullDownY.coerceAtLeast(0f)
                    if (y > 0.5f) {
                        val t = (y / fullH).coerceIn(0f, 1f)
                        val s = 1f - 0.055f * kotlin.math.min(1f, t * 2.2f)
                        scaleX = s
                        scaleY = s
                        translationY = y
                        val topCornerDp = (34f * kotlin.math.min(1f, t * 5.0f)).dp
                        val botCornerDp = (24f * kotlin.math.min(1f, t * 4.0f)).dp
                        shape = RoundedCornerShape(
                            topStart = topCornerDp,
                            topEnd = topCornerDp,
                            bottomStart = botCornerDp,
                            bottomEnd = botCornerDp
                        )
                        clip = true
                    }
                }
                .then(
                    if (displayPullDownY > 1f) {
                        val t = sheetProgress
                        val topCornerDp = (34f * kotlin.math.min(1f, t * 5.0f)).dp
                        val botCornerDp = (24f * kotlin.math.min(1f, t * 4.0f)).dp
                        Modifier.border(
                            width = 1.dp,
                            color = Color.White.copy(alpha = (0.22f * kotlin.math.min(1f, t * 5f)).coerceIn(0f, 0.22f)),
                            shape = RoundedCornerShape(
                                topStart = topCornerDp,
                                topEnd = topCornerDp,
                                bottomStart = botCornerDp,
                                bottomEnd = botCornerDp
                            )
                        )
                    } else Modifier
                )
                .captureLiquidBackdrop(playerBackdrop, enabled = hasPlayerSheetOpen)
                .background(baseBg)
        ) {
        // Yigder/Prism ArtworkMesh (cover view) + FullArtworkBlur (lyrics/queue views)
        val fullBlurMix by animateFloatAsState(
            targetValue = if (playerPage == 0) 0f else 1f,
            animationSpec = tween(340),
            label = "prismFullBlurMix"
        )
        if (fullBlurMix < 1f) {
            PrismArtworkMeshBackdrop(
                mesh = prismMesh,
                seamFraction = 0.56f,
                speed = 0.35f,
                held = hasPlayerSheetOpen,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 1f - fullBlurMix }
            )
        }
        if (fullBlurMix > 0f) {
            PrismFullArtworkBlurBackdrop(
                image = prismFullBlur,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = fullBlurMix }
            )
        }
        // Upper Content Area: Cover View (0) vs Lyrics View (1) vs Queue View (2)
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                AnimatedContent(
                    targetState = playerPage,
                    transitionSpec = {
                        (fadeIn(tween(170)) +
                            scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f))) togetherWith
                            (fadeOut(tween(130)) + scaleOut(targetScale = 0.96f, animationSpec = tween(130)))
                    },
                    label = "playerPageSwitch",
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    when (page) {
                        0 -> Box(modifier = Modifier.fillMaxSize().then(pullDownModifier)) {
                            NowPlayingCoverSection(
                                item = activeItem,
                                details = details,
                                artwork = artwork,
                                midBg = mesh3,
                                lyrics = lyrics,
                                activeLineIndex = activeLineIndex,
                                effectivePosMs = effectivePosMs,
                                romanizeMode = vm.settings.romanizeMode,
                                doubleTapSeekEnabled = vm.settings.musicDoubleTapSeek,
                                showLyricPreview = vm.settings.showLyricPreview,
                                onSkipDeltaMs = { delta ->
                                    vm.seekAudioTo(vm.audioPositionMs + delta)
                                },
                                onOpenMore = { showMoreSheet = true },
                                onOpenLyrics = { playerPage = 1 }
                            )
                        }
                        1 -> FullLyricsSection(
                            lyrics = lyrics,
                            activeLineIndex = activeLineIndex,
                            effectivePosMs = effectivePosMs,
                            lyricsOffsetMs = vm.lyricsOffsetMs,
                            fontScale = vm.settings.lyricsFontScale,
                            romanizeMode = vm.settings.romanizeMode,
                            isPlaying = vm.isAudioPlaying,
                            trackKey = activeItem.fullRelativePath,
                            controlsOpen = lyricsControlsOpen,
                            onHideControls = { lyricsControlsOpen = false },
                            onRevealControls = { lyricsControlsOpen = true },
                            onSeekToMs = { targetMs ->
                                vm.seekAudioTo((targetMs - vm.lyricsOffsetMs).coerceAtLeast(0L))
                            },
                            onPickLrc = { lrcPicker.launch(arrayOf("*/*")) }
                        )
                        else -> QueueSection(
                            vm = vm,
                            accentColor = accentDot
                        )
                    }
                }

                // Header: leveled Back button + centered "from <album>" (handle tucked right below) + BG pill
                val headerAlbum = details?.album?.trim().orEmpty()
                val showHeaderAlbum = playerPage == 0 &&
                    headerAlbum.isNotEmpty() &&
                    !headerAlbum.equals("Unknown Album", ignoreCase = true)
                val headerTitle = details?.title ?: activeItem.name.substringBeforeLast('.', activeItem.name)
                val headerArtist = details?.artist ?: (activeItem.pathSegments.lastOrNull() ?: str.unknownArtist)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(pullDownModifier)
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    if (playerPage == 0) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(glassBrush)
                                    .clickable { vm.popOverlay() }
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.ArrowBack,
                                    contentDescription = str.back,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                LiquidGlassRimOverlay(
                                    shape = CircleShape,
                                    isDark = true,
                                    strokeWidthDp = 1.25f,
                                    modifier = Modifier.matchParentSize()
                                )
                            }

                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 56.dp)
                            ) {
                                if (showHeaderAlbum) {
                                    Text(
                                        text = str.fromAlbum(headerAlbum),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color(0xC8FFFFFF),
                                        letterSpacing = 0.2.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .width((36f + 12f * pullFraction).dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.34f + 0.50f * pullFraction))
                                )
                            }

                            if (vm.bgPlayEnabled) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.CenterEnd)
                                        .clip(CircleShape)
                                        .background(glassBrush)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)
                                    ) {
                                        Box(
                                            Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(accentDot)
                                        )
                                        Text(
                                            text = str.bgPill,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                    }
                                    LiquidGlassRimOverlay(
                                        shape = CircleShape,
                                        isDark = true,
                                        strokeWidthDp = 1.15f,
                                        modifier = Modifier.matchParentSize()
                                    )
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .width((36f + 12f * pullFraction).dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.34f + 0.50f * pullFraction))
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(glassBrush)
                                    .clickable { playerPage = 0 }
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.ArrowBack,
                                    contentDescription = str.back,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                                LiquidGlassRimOverlay(
                                    shape = CircleShape,
                                    isDark = true,
                                    strokeWidthDp = 1.25f,
                                    modifier = Modifier.matchParentSize()
                                )
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0x28FFFFFF))
                            ) {
                                if (artwork != null && !artwork.isRecycled) {
                                    Image(
                                        bitmap = artwork.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = BrokenIcons.MusicNote,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (playerPage == 1) headerTitle else str.playingQueue,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (playerPage == 1) {
                                        headerArtist
                                    } else {
                                        str.tracksCountTitle(vm.audioQueue.size, headerTitle)
                                    },
                                    fontSize = 12.sp,
                                    color = Color(0xB8FFFFFF),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(glassBrush)
                                    .clickable { showMoreSheet = true }
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.MoreHoriz,
                                    contentDescription = str.tabMore,
                                    tint = Color.White,
                                    modifier = Modifier.size(19.dp)
                                )
                                LiquidGlassRimOverlay(
                                    shape = CircleShape,
                                    isDark = true,
                                    strokeWidthDp = 1.15f,
                                    modifier = Modifier.matchParentSize()
                                )
                            }
                        }
                    }
                }
            }

            // Shared Bottom Transport & Mode Switcher Deck (auto-hides during fullscreen lyrics scroll)
            AnimatedVisibility(
                visible = playerPage != 1 || lyricsControlsOpen,
                enter = expandVertically(tween(240, easing = PrismLyricEasing)) + fadeIn(tween(200)),
                exit = shrinkVertically(tween(220, easing = PrismLyricEasing)) + fadeOut(tween(160))
            ) {
                Box(modifier = Modifier.fillMaxWidth().then(pullDownModifier)) {
                    BottomTransportDeck(
                        positionMs = vm.audioPositionMs,
                        durationMs = vm.audioDurationMs,
                        codecSummary = details?.codecSummary?.ifEmpty { activeItem.ext.uppercase() } ?: activeItem.ext.uppercase(),
                        showCodec = vm.settings.showAudioCodec,
                        isPlaying = vm.isAudioPlaying,
                        playButtonFill = playFill,
                        playButtonIcon = rawPalette.playButtonIcon,
                        skipButtonTint = skipTint,
                        accentDot = accentDot,
                        playerPage = playerPage,
                        onSeek = { vm.seekAudioTo(it) },
                        onPrevious = { vm.skipToPreviousTrack() },
                        onPlayPause = { vm.toggleAudioPlayPause() },
                        onNext = { vm.skipToNextTrack() },
                        onToggleLyricsPage = { playerPage = if (playerPage == 1) 0 else 1 },
                        onToggleQueuePage = { playerPage = if (playerPage == 2) 0 else 2 }
                    )
                }
            }
            AnimatedVisibility(
                visible = playerPage == 1 && !lyricsControlsOpen,
                enter = fadeIn(tween(200)),
                exit = fadeOut(tween(120))
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { lyricsControlsOpen = true }
                        .padding(top = 8.dp, bottom = 14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(42.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.36f))
                    )
                }
            }
        }
        }

        // In-Player Liquid Glass More Menu (live Music Player refracts behind the sheet)
        PlayerGlassBottomSheet(
            visible = showMoreSheet,
            backdrop = playerBackdrop,
            tintTop = mesh3.copy(alpha = 0.24f),
            tintBottom = baseBg.copy(alpha = 0.50f),
            onDismiss = { showMoreSheet = false }
        ) {
            MusicPlayerMoreSheetContent(
                vm = vm,
                details = details,
                accentColor = playFill,
                onDismiss = { showMoreSheet = false },
                onOpenRomanize = {
                    showMoreSheet = false
                    showRomanizeSheet = true
                },
                onOpenSpeedPitch = {
                    showMoreSheet = false
                    showSpeedPitchDialog = true
                },
                onOpenSleepTimer = {
                    showMoreSheet = false
                    showSleepTimerDialog = true
                },
                onOpenMetadata = {
                    showMoreSheet = false
                    showMetadataDialog = true
                },
                onPickLrc = {
                    showMoreSheet = false
                    lrcPicker.launch(arrayOf("*/*"))
                }
            )
        }

        // In-Player Liquid Glass Romanize Sheet (live Music Player refracts behind the sheet)
        PlayerGlassBottomSheet(
            visible = showRomanizeSheet,
            backdrop = playerBackdrop,
            tintTop = mesh3.copy(alpha = 0.24f),
            tintBottom = baseBg.copy(alpha = 0.50f),
            onDismiss = { showRomanizeSheet = false }
        ) {
            RomanizeOptionsContent(
                currentMode = vm.settings.romanizeMode,
                inkColor = Color.White,
                mutedColor = Color(0xB8FFFFFF),
                accentColor = playFill,
                selectedBg = Color.White.copy(alpha = 0.16f),
                onSelectMode = { mode ->
                    vm.updateSettings(vm.settings.copy(romanizeMode = mode))
                    showRomanizeSheet = false
                }
            )
        }
    }

    if (showSpeedPitchDialog) {
        SpeedAndPitchDialog(
            speed = vm.audioSpeed,
            pitch = vm.audioPitch,
            bgColor = baseBg,
            accentColor = playFill,
            onChange = { spd, pit -> vm.setAudioSpeedAndPitch(spd, pit) },
            onDismiss = { showSpeedPitchDialog = false }
        )
    }

    if (showSleepTimerDialog) {
        SleepTimerDialog(
            remainingSec = vm.sleepTimerRemainingSec,
            stopAfterTrack = vm.stopAfterCurrentTrack,
            bgColor = baseBg,
            accentColor = playFill,
            onSelectMinutes = { mins ->
                vm.setSleepTimerMinutes(mins)
                showSleepTimerDialog = false
            },
            onSelectEndOfTrack = {
                vm.setSleepTimerEndOfTrack()
                showSleepTimerDialog = false
            },
            onDismiss = { showSleepTimerDialog = false }
        )
    }

    if (showMetadataDialog) {
        AudioMetadataDialog(
            item = activeItem,
            details = details,
            artwork = artwork,
            bgColor = baseBg,
            accentColor = playFill,
            onEdit = {
                showMetadataDialog = false
                showMetadataEditor = true
            },
            onDismiss = { showMetadataDialog = false }
        )
    }

    if (showMetadataEditor) {
        AudioMetadataEditorDialog(
            item = activeItem,
            vm = vm,
            fallbackArtwork = artwork,
            bgColor = baseBg,
            accentColor = playFill,
            accentContentColor = rawPalette.playButtonIcon,
            onDismiss = { showMetadataEditor = false }
        )
    }
    }
}

@Composable
private fun NowPlayingCoverSection(
    item: FileItem,
    details: AudioTrackDetails?,
    artwork: Bitmap?,
    midBg: Color,
    lyrics: ParsedLyrics?,
    activeLineIndex: Int,
    effectivePosMs: Long,
    romanizeMode: RomanizeMode,
    doubleTapSeekEnabled: Boolean,
    showLyricPreview: Boolean,
    onSkipDeltaMs: (Long) -> Unit,
    onOpenMore: () -> Unit,
    onOpenLyrics: () -> Unit
) {
    val str = LocalAppStrings.current
    val displayTitle = details?.title ?: item.name.substringBeforeLast('.', item.name)
    val displayArtist = details?.artist ?: (item.pathSegments.lastOrNull() ?: str.unknownArtist)
    var skipFeedbackDelta by remember(item.fullRelativePath) { mutableStateOf<Long?>(null) }
    var skipFeedbackToken by remember(item.fullRelativePath) { mutableIntStateOf(0) }

    LaunchedEffect(skipFeedbackToken) {
        if (skipFeedbackToken > 0) {
            delay(650L)
            skipFeedbackDelta = null
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full-bleed cover art fading behind title, with optional double-tap left/right edge 5s skip
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.84f)
                .then(
                    if (doubleTapSeekEnabled) {
                        Modifier.pointerInput(item.fullRelativePath, doubleTapSeekEnabled) {
                            detectTapGestures(
                                onDoubleTap = { tapOffset ->
                                    val w = size.width.toFloat().coerceAtLeast(1f)
                                    val delta = when {
                                        tapOffset.x < w * 0.38f -> -5_000L
                                        tapOffset.x > w * 0.62f -> 5_000L
                                        else -> 0L
                                    }
                                    if (delta != 0L) {
                                        onSkipDeltaMs(delta)
                                        skipFeedbackDelta = delta
                                        skipFeedbackToken++
                                    }
                                }
                            )
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        drawRect(
                            brush = Brush.verticalGradient(
                                0.0f to Color.Black,
                                0.58f to Color.Black,
                                0.84f to Color(0x78000000),
                                0.95f to Color(0x18000000),
                                1.0f to Color.Transparent
                            ),
                            blendMode = BlendMode.DstIn
                        )
                    }
            ) {
                if (artwork != null && !artwork.isRecycled) {
                    Image(
                        bitmap = artwork.asImageBitmap(),
                        contentDescription = displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = 1.06f
                                scaleY = 1.06f
                            }
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = 0.14f),
                                        midBg.copy(alpha = 0.65f)
                                    )
                                )
                            )
                    ) {
                        Icon(
                            imageVector = BrokenIcons.MusicNote,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.34f),
                            modifier = Modifier.size(120.dp)
                        )
                    }
                }
            }

            val badgeDelta = skipFeedbackDelta
            if (badgeDelta != null) {
                Box(
                    modifier = Modifier
                        .align(if (badgeDelta < 0L) Alignment.CenterStart else Alignment.CenterEnd)
                        .padding(horizontal = 24.dp)
                        .clip(CircleShape)
                        .background(Color(0xA60B0F1A))
                        .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                        .padding(horizontal = 16.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = if (badgeDelta < 0L) "-5s" else "+5s",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
        }

        // Bottom-aligned Song Title + Artist + More button + Current Lyrics Line directly above progress bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayTitle,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Medium,
                        letterSpacing = (-0.70).sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = displayArtist,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Normal,
                        letterSpacing = (-0.38).sp,
                        color = Color(0xCCFFFFFF),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(0x28FFFFFF))
                        .border(1.dp, Color(0x36FFFFFF), CircleShape)
                        .clickable(onClick = onOpenMore)
                ) {
                    Icon(
                        imageVector = BrokenIcons.MoreHoriz,
                        contentDescription = str.moreOptionsDesc,
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            if (showLyricPreview) {
            Spacer(Modifier.height(10.dp))

            // Single active lyric line with word-to-word highlight + space-aware tail reveal + '>' chevron
            val rawPreviewLine = when {
                lyrics == null || lyrics.lines.isEmpty() -> null
                lyrics.isSynced && activeLineIndex in lyrics.lines.indices -> lyrics.lines[activeLineIndex]
                else -> lyrics.lines.firstOrNull()
            }
            val previewLine = remember(rawPreviewLine, romanizeMode) {
                if (rawPreviewLine == null) null
                else if (romanizeMode.isInstead) LyricsRomanizer.romanizeLineWords(rawPreviewLine, romanizeMode)
                else rawPreviewLine
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onOpenLyrics)
                    .padding(top = 2.dp, bottom = 2.dp)
            ) {
                if (previewLine != null && previewLine.isInstrumental) {
                    val breakDur = (previewLine.endMs - previewLine.startMs).coerceAtLeast(1L)
                    val breakProg = ((effectivePosMs - previewLine.startMs).toFloat() / breakDur.toFloat()).coerceIn(0f, 1f)
                    InstrumentalBreakDots(
                        progress = breakProg,
                        isActive = true,
                        isPast = false,
                        dotSize = 8.5.dp,
                        spacing = 2.dp,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        imageVector = BrokenIcons.ChevronRight,
                        contentDescription = str.openFullLyricsDesc,
                        tint = Color(0x99FFFFFF),
                        modifier = Modifier.size(18.dp)
                    )
                } else if (previewLine != null) {
                    val isSyncedLine = lyrics?.isSynced == true
                    val annotatedPreview = buildWordSyncedAnnotatedString(
                        line = previewLine,
                        effectivePosMs = effectivePosMs,
                        isSynced = isSyncedLine,
                        isActiveLine = true,
                        glow = true
                    )
                    val lineDuration = (previewLine.endMs - previewLine.startMs).coerceAtLeast(1L)
                    val lineProgress = if (isSyncedLine) {
                        ((effectivePosMs - previewLine.startMs).toFloat() / lineDuration.toFloat()).coerceIn(0f, 1f)
                    } else 0f

                    val hScrollState = rememberScrollState()
                    LaunchedEffect(previewLine.startMs, previewLine.text) {
                        hScrollState.scrollTo(0)
                    }
                    LaunchedEffect(lineProgress, hScrollState.maxValue, isSyncedLine) {
                        val maxScroll = hScrollState.maxValue
                        if (maxScroll > 0) {
                            if (isSyncedLine) {
                                // Show start of line initially; once space runs out (>32% progress),
                                // smoothly slide to reveal the end/backwards portion of the line.
                                val revealFrac = ((lineProgress - 0.32f) / 0.58f).coerceIn(0f, 1f)
                                hScrollState.scrollTo((maxScroll * revealFrac).roundToInt())
                            } else {
                                kotlinx.coroutines.delay(900L)
                                hScrollState.animateScrollTo(maxScroll, tween(2200))
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                            .drawWithContent {
                                drawContent()
                                val maxS = hScrollState.maxValue
                                if (maxS > 0) {
                                    val curS = hScrollState.value
                                    val leftStop = if (curS > 2) 0.05f else 0.0f
                                    val rightStop = if (curS < maxS - 2) 0.94f else 1.0f
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            0.0f to if (leftStop > 0f) Color.Transparent else Color.Black,
                                            leftStop to Color.Black,
                                            rightStop to Color.Black,
                                            1.0f to if (rightStop < 1f) Color.Transparent else Color.Black
                                        ),
                                        blendMode = BlendMode.DstIn
                                    )
                                }
                            }
                            .horizontalScroll(hScrollState, enabled = false)
                    ) {
                        Text(
                            text = annotatedPreview,
                            fontSize = 15.sp,
                            fontFamily = GlimpseFontFamily,
                            fontWeight = FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = BrokenIcons.ChevronRight,
                        contentDescription = str.openFullLyricsDesc,
                        tint = Color(0x99FFFFFF),
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text(
                        text = str.addLrcLyrics,
                        fontSize = 14.sp,
                        color = Color(0x78FFFFFF)
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = BrokenIcons.ChevronRight,
                        contentDescription = str.addLrcLyrics,
                        tint = Color(0x78FFFFFF),
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
            }
        }
    }
}

// =========================================================================
// Yigder/Prism Lyrics Mechanics (glow halo, focus blur, smooth settle, fullscreen)
// =========================================================================
private val PrismLyricEasing = CubicBezierEasing(0.2f, 0.6f, 0.25f, 1f)
private const val PRISM_LYRIC_SETTLE_MS = 500
private const val PRISM_LYRICS_RETURN_MS = 4_000L
private const val PRISM_GLOW_OUTLINE = 0.07f
private val PRISM_GLOW_BLUR = 3.dp
private val PRISM_FALLOFF_ALPHA = floatArrayOf(1f, 0.80f, 0.70f, 0.58f, 0.46f)
private val PRISM_FALLOFF_BLUR = arrayOf(0.dp, 1.dp, 1.dp, 1.7.dp, 2.4.dp)

private fun prismSettleStep(left: Float, before: Float, now: Float): Float =
    if (before >= 1f || now >= 1f) left else left * ((now - before) / (1f - before)).coerceIn(0f, 1f)

private fun prismFocusBlurStep(now: Float, to: Float): Float =
    if (now == to) to else round(now * 2f) / 2f

private fun prismBlurSigma(radiusPx: Float): Float =
    if (radiusPx <= 0f) 0f else radiusPx * 0.57735f + 0.5f

private suspend fun LazyListState.prismSettleLine(
    lead: Int,
    animateScroll: Boolean,
    liftPx: Float
) {
    fun away(): Float? {
        val info = layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == lead } ?: return null
        return item.offset - liftPx
    }
    val initialBy = away()
    if (initialBy == null) {
        if (animateScroll) {
            try { animateScrollToItem(index = lead, scrollOffset = -liftPx.toInt()) } catch (_: Exception) {}
        } else {
            try { scrollToItem(index = lead, scrollOffset = -liftPx.toInt()) } catch (_: Exception) {}
        }
        return
    }
    if (abs(initialBy) < 1f) return
    if (!animateScroll) {
        scrollBy(initialBy)
        return
    }
    scroll {
        var left: Float = initialBy
        var before = 0f
        animate(0f, 1f, animationSpec = tween(PRISM_LYRIC_SETTLE_MS, easing = PrismLyricEasing)) { now, _ ->
            val currentLeft = away() ?: left
            left = currentLeft - scrollBy(prismSettleStep(currentLeft, before, now))
            before = now
        }
    }
}

private fun Modifier.prismFocusBlur(
    now: () -> Dp,
    to: Dp,
    most: Dp,
    alpha: () -> Float
): Modifier = if (Build.VERSION.SDK_INT < 31) {
    this.graphicsLayer { this.alpha = alpha() }
} else {
    this
        .drawWithContent {
            val cur = now()
            if (cur <= 0.dp) {
                drawContent()
            } else {
                val reach = ceil(3f * prismBlurSigma(maxOf(most, cur).toPx())) + 2f
                clipRect(-reach, -reach, size.width + reach, size.height + reach) {
                    this@drawWithContent.drawContent()
                }
            }
        }
        .graphicsLayer {
            val px = prismFocusBlurStep(now().toPx(), to.toPx())
            renderEffect = if (px > 0f) BlurEffect(px, px, TileMode.Decal) else null
            this.alpha = alpha()
        }
}

private class PrismControlsOnScroll(
    private val onHide: () -> Unit,
    private val onReveal: () -> Unit
) : NestedScrollConnection {
    private var acc = 0f
    private var switched = false
    private val threshold = 42f

    fun resetDrag() {
        acc = 0f
        switched = false
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.Drag || switched) return Offset.Zero
        acc += available.y
        when {
            acc < -threshold -> {
                switched = true
                onHide()
            }
            acc > threshold -> {
                switched = true
                onReveal()
            }
        }
        return Offset.Zero
    }
}

private fun buildWordSyncedHaloString(
    line: LyricLine,
    effectivePosMs: Long,
    isSynced: Boolean
): AnnotatedString {
    if (!isSynced) return AnnotatedString("")
    if (line.words.isEmpty()) {
        return buildAnnotatedString {
            withStyle(SpanStyle(color = Color.White.copy(alpha = 0.82f))) {
                append(line.text)
            }
        }
    }
    return buildAnnotatedString {
        line.words.forEachIndexed { idx, w ->
            if (idx > 0) append(" ")
            val chars = w.text
            val charCount = chars.length.coerceAtLeast(1)
            val wordSpan = (w.endMs - w.startMs).coerceAtLeast(1L)
            for (cIdx in chars.indices) {
                val letterStart = w.startMs + (wordSpan * cIdx) / charCount
                val letterEnd = w.startMs + (wordSpan * (cIdx + 1)) / charCount
                val letterDur = (letterEnd - letterStart).coerceAtLeast(1L)
                val progress = when {
                    effectivePosMs >= letterEnd -> 1f
                    effectivePosMs <= letterStart -> 0f
                    else -> ((effectivePosMs - letterStart).toFloat() / letterDur.toFloat()).coerceIn(0f, 1f)
                }
                val a = if (progress > 0.08f) 0.85f * progress else 0f
                withStyle(
                    SpanStyle(
                        color = Color.White.copy(alpha = a),
                        fontWeight = FontWeight.Normal,
                        fontFamily = GlimpseFontFamily
                    )
                ) {
                    append(chars[cIdx])
                }
            }
        }
    }
}

@Composable
private fun FullLyricsSection(
    lyrics: ParsedLyrics?,
    activeLineIndex: Int,
    effectivePosMs: Long,
    lyricsOffsetMs: Long,
    fontScale: Float,
    romanizeMode: RomanizeMode,
    isPlaying: Boolean,
    trackKey: String,
    controlsOpen: Boolean,
    onHideControls: () -> Unit,
    onRevealControls: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onPickLrc: () -> Unit
) {
    val str = LocalAppStrings.current
    val listState = rememberLazyListState()
    var browsing by remember(trackKey) { mutableStateOf(false) }
    var placedInitial by remember(trackKey) { mutableStateOf(false) }
    val controlsOnScroll = remember {
        PrismControlsOnScroll(
            onHide = onHideControls,
            onReveal = onRevealControls
        )
    }

    // Track user drags to temporarily unblur lyrics (like Yigder/Prism) and reset scroll hysteresis
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) {
                browsing = true
                controlsOnScroll.resetDrag()
            }
        }
    }

    // Return smoothly to the active line after 4s of idle playback
    LaunchedEffect(browsing, listState.isScrollInProgress, isPlaying) {
        if (browsing && !listState.isScrollInProgress && isPlaying) {
            delay(PRISM_LYRICS_RETURN_MS)
            browsing = false
        }
    }

    val baseDensity = LocalBaseDensity.current ?: LocalDensity.current
    val liftPx = with(baseDensity) { 104.dp.toPx() }
    LaunchedEffect(activeLineIndex, browsing, trackKey) {
        if (lyrics != null && lyrics.isSynced && !browsing && activeLineIndex in lyrics.lines.indices) {
            listState.prismSettleLine(
                lead = activeLineIndex,
                animateScroll = placedInitial,
                liftPx = liftPx
            )
            placedInitial = true
        }
    }

    CompositionLocalProvider(LocalDensity provides baseDensity) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 68.dp, start = 22.dp, end = 22.dp)
        ) {
            // Lyrics body
            if (lyrics == null || lyrics.lines.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onRevealControls() }
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = str.noEmbeddedOrLrcLyrics,
                            fontSize = 14.sp,
                            color = Color(0x99FFFFFF),
                            textAlign = TextAlign.Center
                        )
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x2CFFFFFF))
                                .border(1.dp, Color(0x48FFFFFF), CircleShape)
                                .clickable(onClick = onPickLrc)
                                .padding(horizontal = 18.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = str.loadLrc,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
            } else {
                val clampedScale = fontScale.coerceIn(0.75f, 1.50f)
                val activeFontSp = (26f * clampedScale).sp
                val inactiveFontSp = (24f * clampedScale).sp
                val activeLineHeightSp = (34f * clampedScale).sp
                val inactiveLineHeightSp = (32f * clampedScale).sp
                val stanzaGapDp = (26f * clampedScale.coerceAtMost(1.25f)).dp
                val canBlur = Build.VERSION.SDK_INT >= 31
                val haloStrokePx = with(baseDensity) { activeFontSp.toPx() * PRISM_GLOW_OUTLINE }
                val mostBlurDp = PRISM_FALLOFF_BLUR.last()

                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(stanzaGapDp),
                    contentPadding = PaddingValues(top = 26.dp, bottom = 180.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .nestedScroll(controlsOnScroll)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = Brush.verticalGradient(
                                    0.0f to Color.Transparent,
                                    0.06f to Color.Black,
                                    0.86f to Color.Black,
                                    1.0f to Color.Transparent
                                ),
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    itemsIndexed(lyrics.lines) { idx, line ->
                        val isActive = lyrics.isSynced && idx == activeLineIndex
                        val isPast = lyrics.isSynced && activeLineIndex >= 0 && idx < activeLineIndex
                        val distance = if (lyrics.isSynced && activeLineIndex >= 0) abs(idx - activeLineIndex) else 0
                        val step = distance.coerceAtMost(PRISM_FALLOFF_ALPHA.lastIndex)

                        val blurTo = if (!lyrics.isSynced || !canBlur || browsing || isActive) 0.dp else PRISM_FALLOFF_BLUR[step]
                        val blurNow = animateDpAsState(
                            targetValue = blurTo,
                            animationSpec = tween(PRISM_LYRIC_SETTLE_MS, easing = PrismLyricEasing),
                            label = "prismLyricBlur"
                        )
                        val targetAlpha = when {
                            !lyrics.isSynced -> 0.95f
                            isActive -> 1f
                            browsing -> 0.80f
                            else -> PRISM_FALLOFF_ALPHA[step]
                        }
                        val alphaNow = animateFloatAsState(
                            targetValue = targetAlpha,
                            animationSpec = tween(PRISM_LYRIC_SETTLE_MS, easing = PrismLyricEasing),
                            label = "prismLyricAlpha"
                        )
                        val lineScale by animateFloatAsState(
                            targetValue = if (isActive || !lyrics.isSynced) 1f else 0.98f,
                            animationSpec = tween(PRISM_LYRIC_SETTLE_MS, easing = PrismLyricEasing),
                            label = "prismLyricScale"
                        )

                        if (line.isInstrumental) {
                            val breakDur = (line.endMs - line.startMs).coerceAtLeast(1L)
                            val breakProg = if (isActive) {
                                ((effectivePosMs - line.startMs).toFloat() / breakDur.toFloat()).coerceIn(0f, 1f)
                            } else if (isPast) 1f else 0f

                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = lineScale
                                        scaleY = lineScale
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                        alpha = alphaNow.value
                                    }
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = lyrics.isSynced) {
                                        browsing = false
                                        onSeekToMs(line.startMs)
                                    }
                                    .padding(vertical = (8f * clampedScale).dp)
                            ) {
                                InstrumentalBreakDots(
                                    progress = breakProg,
                                    isActive = isActive,
                                    isPast = isPast,
                                    dotSize = (13.5f * clampedScale).dp,
                                    spacing = (3f * clampedScale).dp
                                )
                            }
                        } else {
                            val displayLine = remember(line, romanizeMode) {
                                if (romanizeMode.isInstead) LyricsRomanizer.romanizeLineWords(line, romanizeMode)
                                else line
                            }
                            val subRomanText = remember(line.text, romanizeMode) {
                                if (romanizeMode.isUnderLine) LyricsRomanizer.romanizeLine(line.text, romanizeMode)
                                else null
                            }
                            val mainStyle = TextStyle(
                                fontSize = if (isActive) activeFontSp else inactiveFontSp,
                                lineHeight = if (isActive) activeLineHeightSp else inactiveLineHeightSp,
                                letterSpacing = (-0.25).sp,
                                fontFamily = GlimpseFontFamily,
                                fontWeight = FontWeight.Normal
                            )

                            val frontText = if (isActive) {
                                buildWordSyncedAnnotatedString(
                                    line = displayLine,
                                    effectivePosMs = effectivePosMs,
                                    isSynced = true,
                                    isActiveLine = true,
                                    glow = !canBlur
                                )
                            } else {
                                AnnotatedString(displayLine.text)
                            }

                            val hasHalo = isActive && canBlur && lyrics.isSynced
                            val haloText = if (hasHalo) {
                                buildWordSyncedHaloString(
                                    line = displayLine,
                                    effectivePosMs = effectivePosMs,
                                    isSynced = true
                                )
                            } else null

                            Column(
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = lineScale
                                        scaleY = lineScale
                                        transformOrigin = TransformOrigin(0f, 0.5f)
                                    }
                                    .prismFocusBlur(
                                        now = { blurNow.value },
                                        to = blurTo,
                                        most = mostBlurDp,
                                        alpha = { alphaNow.value }
                                    )
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        if (lyrics.isSynced) {
                                            browsing = false
                                            onSeekToMs(line.startMs)
                                        } else {
                                            if (controlsOpen) onHideControls() else onRevealControls()
                                        }
                                    }
                                    .padding(vertical = 2.dp)
                            ) {
                                if (haloText != null) {
                                    Box(modifier = Modifier.fillMaxWidth(), propagateMinConstraints = true) {
                                        Text(
                                            text = haloText,
                                            style = mainStyle.copy(
                                                drawStyle = Stroke(width = haloStrokePx, join = StrokeJoin.Round)
                                            ),
                                            modifier = Modifier
                                                .matchParentSize()
                                                .blur(PRISM_GLOW_BLUR, BlurredEdgeTreatment.Unbounded)
                                        )
                                        Text(
                                            text = frontText,
                                            style = mainStyle,
                                            color = Color.White,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                } else {
                                    Text(
                                        text = frontText,
                                        style = mainStyle,
                                        color = Color.White,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                if (subRomanText != null) {
                                    Text(
                                        text = subRomanText,
                                        fontSize = ((if (isActive) 16.5f else 15f) * clampedScale).sp,
                                        lineHeight = ((if (isActive) 22f else 20f) * clampedScale).sp,
                                        fontFamily = GlimpseFontFamily,
                                        fontWeight = FontWeight.Normal,
                                        color = Color.White.copy(alpha = if (isActive) 0.85f else 0.72f),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Source badge pill (auto-hides with bottom deck during fullscreen lyrics)
            AnimatedVisibility(
                visible = controlsOpen,
                enter = expandVertically(tween(220, easing = PrismLyricEasing)) + fadeIn(tween(180)),
                exit = shrinkVertically(tween(200, easing = PrismLyricEasing)) + fadeOut(tween(140))
            ) {
                val hasLyrics = lyrics != null && lyrics.lines.isNotEmpty()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp)
                ) {
                    val offsetSuffix = if (lyricsOffsetMs != 0L) {
                        val sec = lyricsOffsetMs / 1000.0
                        String.format(" · %+.1fs", sec)
                    } else ""
                    val badgeLabel = (lyrics?.sourceLabel ?: str.noLyrics) + offsetSuffix

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x26FFFFFF))
                            .border(1.dp, Color(0x36FFFFFF), CircleShape)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = BrokenIcons.ChatBubbleOutline,
                            contentDescription = null,
                            tint = Color(0xCCFFFFFF),
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = badgeLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xE6FFFFFF)
                        )
                    }

                    if (!hasLyrics) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x26FFFFFF))
                                .border(1.dp, Color(0x36FFFFFF), CircleShape)
                                .clickable(onClick = onPickLrc)
                                .padding(horizontal = 13.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = str.loadLrc,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueSection(
    vm: GlimpseViewModel,
    accentColor: Color
) {
    val str = LocalAppStrings.current
    val queueListState = rememberLazyListState()
    var hasSyncedInitial by remember { mutableStateOf(false) }

    LaunchedEffect(vm.audioQueueIndex, vm.audioQueue.size) {
        if (vm.audioQueue.isEmpty() || vm.audioQueueIndex !in vm.audioQueue.indices) return@LaunchedEffect
        val targetIdx = (vm.audioQueueIndex - 1).coerceIn(0, vm.audioQueue.lastIndex)
        try {
            if (!hasSyncedInitial) {
                queueListState.scrollToItem(targetIdx)
                hasSyncedInitial = true
            } else {
                queueListState.animateScrollToItem(targetIdx)
            }
        } catch (_: Exception) {}
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(top = 72.dp, start = 20.dp, end = 20.dp)
    ) {

        // Shuffle & Repeat quick chips
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (vm.shuffleEnabled) Color(0x38FFFFFF) else Color(0x1EFFFFFF))
                    .border(1.dp, if (vm.shuffleEnabled) accentColor else Color(0x30FFFFFF), CircleShape)
                    .clickable { vm.shuffleEnabled = !vm.shuffleEnabled }
                    .padding(horizontal = 13.dp, vertical = 7.dp)
            ) {
                Icon(BrokenIcons.Shuffle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Text(
                    text = if (vm.shuffleEnabled) str.shuffleOn else str.shuffleOff,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (vm.repeatMode != RepeatMode.Off) Color(0x38FFFFFF) else Color(0x1EFFFFFF))
                    .border(1.dp, if (vm.repeatMode != RepeatMode.Off) accentColor else Color(0x30FFFFFF), CircleShape)
                    .clickable { vm.cycleRepeatMode() }
                    .padding(horizontal = 13.dp, vertical = 7.dp)
            ) {
                Icon(
                    imageVector = if (vm.repeatMode == RepeatMode.One) BrokenIcons.RepeatOne else BrokenIcons.Repeat,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = str.repeatLabel(vm.repeatMode),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyColumn(
            state = queueListState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp),
            modifier = Modifier.weight(1f).fillMaxWidth()
        ) {
            itemsIndexed(vm.audioQueue, key = { idx, t -> "${idx}_${t.fullRelativePath}" }) { idx, track ->
                val isCurrent = idx == vm.audioQueueIndex
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isCurrent) Color(0x2EFFFFFF) else Color(0x14FFFFFF))
                        .border(
                            width = 1.dp,
                            color = if (isCurrent) accentColor.copy(alpha = 0.85f) else Color(0x22FFFFFF),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable { vm.playQueueIndex(idx) }
                        .padding(horizontal = 11.dp, vertical = 9.dp)
                ) {
                    FileThumbnailBadge(
                        item = track,
                        vm = vm,
                        modifier = Modifier.size(40.dp),
                        cornerRadius = 11.dp,
                        iconSize = 20.dp
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.name.substringBeforeLast('.', track.name),
                            fontSize = 14.sp,
                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${track.ext.uppercase()} · ${formatBytes(track.size)}",
                            fontSize = 11.sp,
                            color = Color(0x99FFFFFF),
                            maxLines = 1
                        )
                    }
                    if (isCurrent) {
                        Icon(
                            imageVector = BrokenIcons.Equalizer,
                            contentDescription = str.nowPlaying,
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    } else if (vm.audioQueue.size > 1) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable { vm.removeFromQueue(idx) }
                        ) {
                            Icon(
                                imageVector = BrokenIcons.Close,
                                contentDescription = str.remove,
                                tint = Color(0x88FFFFFF),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BottomTransportDeck(
    positionMs: Long,
    durationMs: Long,
    codecSummary: String,
    showCodec: Boolean,
    isPlaying: Boolean,
    playButtonFill: Color,
    playButtonIcon: Color,
    skipButtonTint: Color,
    accentDot: Color,
    playerPage: Int,
    onSeek: (Long) -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onToggleLyricsPage: () -> Unit,
    onToggleQueuePage: () -> Unit
) {
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }

    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    val safeDuration = durationMs.coerceAtLeast(1L)
    val liveFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val displayFraction = if (isScrubbing) scrubFraction else liveFraction
    val displayPosMs = if (isScrubbing) (scrubFraction * safeDuration).toLong() else positionMs
    val remainingMs = (durationMs - displayPosMs).coerceAtLeast(0L)

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 0.dp, bottom = 12.dp)
    ) {
        // 1. Sleek Progress Bar (matching 19311.png & 19312.png)
        BoxWithConstraints(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier
                .fillMaxWidth()
                .height(16.dp)
                .pointerInput(safeDuration) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        onSeek((frac * safeDuration).toLong())
                    }
                }
                .pointerInput(safeDuration) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            isScrubbing = true
                            scrubFraction = (offset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            scrubFraction = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            onSeek((scrubFraction * safeDuration).toLong())
                            isScrubbing = false
                        },
                        onDragCancel = {
                            isScrubbing = false
                        }
                    )
                }
        ) {
            val trackHeight = if (isScrubbing) 6.dp else 4.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(CircleShape)
                    .background(Color(0x38FFFFFF))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(displayFraction)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }

        // 2. Timestamps + Codec / Bitrate / kHz Badge (19311.png)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = formatTrackTime(displayPosMs),
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xCCFFFFFF)
            )
            if (showCodec) {
                Text(
                    text = codecSummary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xB8FFFFFF),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
            Text(
                text = "-${formatTrackTime(remainingMs)}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xCCFFFFFF)
            )
        }

        Spacer(Modifier.height(22.dp))

        // 3. Transport Controls matching 19314.jpg (|<  [Organic Pebble Play/Pause]  >|)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(38.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth()
        ) {
            val prevInteraction = remember { MutableInteractionSource() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(52.dp)
                    .springPress(prevInteraction, 0.84f)
                    .clip(CircleShape)
                    .clickable(interactionSource = prevInteraction, indication = null, onClick = onPrevious)
            ) {
                Icon(
                    imageVector = BrokenIcons.SkipPrevious,
                    contentDescription = str.prevTrackDesc,
                    tint = skipButtonTint,
                    modifier = Modifier.size(34.dp)
                )
            }

            // Organic asymmetric tilted pebble Play/Pause button from 19314.jpg
            val playInteraction = remember { MutableInteractionSource() }
            val pebbleShape = RoundedCornerShape(
                topStart = 38.dp,
                topEnd = 28.dp,
                bottomEnd = 38.dp,
                bottomStart = 28.dp
            )
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .width(74.dp * m.scale)
                    .height(68.dp * m.scale)
                    .springPress(playInteraction, 0.86f)
                    .rotate(-16f)
                    .shadow(12.dp, pebbleShape, ambientColor = Color(0x55000000), spotColor = Color(0x55000000))
                    .clip(pebbleShape)
                    .background(playButtonFill)
                    .clickable(interactionSource = playInteraction, indication = null, onClick = onPlayPause)
            ) {
                Icon(
                    imageVector = if (isPlaying) BrokenIcons.Pause else BrokenIcons.PlayArrow,
                    contentDescription = if (isPlaying) str.pauseDesc else str.playDesc,
                    tint = playButtonIcon,
                    modifier = Modifier
                        .rotate(16f)
                        .size(34.dp)
                )
            }

            val nextInteraction = remember { MutableInteractionSource() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(52.dp)
                    .springPress(nextInteraction, 0.84f)
                    .clip(CircleShape)
                    .clickable(interactionSource = nextInteraction, indication = null, onClick = onNext)
            ) {
                Icon(
                    imageVector = BrokenIcons.SkipNext,
                    contentDescription = str.nextTrackDesc,
                    tint = skipButtonTint,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        Spacer(Modifier.height(22.dp))

        // 4. Bottom Lyrics & Playlist/Queue Mode Switcher Pill
        Box(
            modifier = Modifier
                .height(54.dp * m.scale)
                .clip(CircleShape)
                .background(Color(0x28FFFFFF))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(4.dp)
            ) {
                ModePillTab(
                    icon = BrokenIcons.ChatBubbleOutline,
                    contentDescription = str.fieldLyrics,
                    active = playerPage == 1,
                    accentDot = accentDot,
                    onClick = onToggleLyricsPage
                )
                ModePillTab(
                    icon = BrokenIcons.FormatListBulleted,
                    contentDescription = str.queueTab,
                    active = playerPage == 2,
                    accentDot = accentDot,
                    onClick = onToggleQueuePage
                )
            }
            LiquidGlassRimOverlay(
                shape = CircleShape,
                isDark = true,
                strokeWidthDp = 1.25f,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

@Composable
private fun ModePillTab(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean,
    accentDot: Color,
    onClick: () -> Unit
) {
    val m = LocalGlimpseMetrics.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .width(58.dp * m.scale)
            .fillMaxHeight()
            .springPress(interaction, 0.85f)
            .clip(CircleShape)
            .background(if (active) Color(0x2EFFFFFF) else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) Color.White else Color(0xB8FFFFFF),
            modifier = Modifier.size(20.dp)
        )
        if (active) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 3.dp)
                    .width(12.dp)
                    .height(2.5.dp)
                    .clip(CircleShape)
                    .background(accentDot)
            )
        }
    }
}

private fun buildWordSyncedAnnotatedString(
    line: LyricLine,
    effectivePosMs: Long,
    isSynced: Boolean,
    isActiveLine: Boolean,
    glow: Boolean
): AnnotatedString {
    if (!isSynced || !isActiveLine || line.words.isEmpty()) {
        return AnnotatedString(line.text)
    }
    return buildAnnotatedString {
        line.words.forEachIndexed { idx, w ->
            if (idx > 0) append(" ")
            val chars = w.text
            val charCount = chars.length.coerceAtLeast(1)
            val wordSpan = (w.endMs - w.startMs).coerceAtLeast(1L)

            for (cIdx in chars.indices) {
                val letterStart = w.startMs + (wordSpan * cIdx) / charCount
                val letterEnd = w.startMs + (wordSpan * (cIdx + 1)) / charCount
                val letterDur = (letterEnd - letterStart).coerceAtLeast(1L)
                val progress = when {
                    effectivePosMs >= letterEnd -> 1f
                    effectivePosMs <= letterStart -> 0f
                    else -> ((effectivePosMs - letterStart).toFloat() / letterDur.toFloat()).coerceIn(0f, 1f)
                }
                val alpha = 0.44f + 0.56f * progress
                val shadow = if (glow && progress > 0.12f) {
                    Shadow(
                        color = Color.White.copy(alpha = 0.72f * progress),
                        offset = Offset.Zero,
                        blurRadius = 16f * progress
                    )
                } else null

                withStyle(
                    SpanStyle(
                        color = Color.White.copy(alpha = alpha),
                        fontWeight = FontWeight.Normal,
                        fontFamily = GlimpseFontFamily,
                        shadow = shadow
                    )
                ) {
                    append(chars[cIdx])
                }
            }
        }
    }
}

@Composable
private fun PlayerGlassBottomSheet(
    visible: Boolean,
    backdrop: LiquidBackdropState?,
    tintTop: Color,
    tintBottom: Color,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit
) {
    BackHandler(enabled = visible) {
        onDismiss()
    }

    var dragY by remember(visible) { mutableFloatStateOf(0f) }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(180)),
        modifier = Modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.42f))
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { onDismiss() })
                }
        )
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)) +
            slideInVertically(
                animationSpec = spring(dampingRatio = 0.66f, stiffness = 480f),
                initialOffsetY = { it / 2 }
            ) +
            scaleIn(
                initialScale = 0.94f,
                animationSpec = spring(dampingRatio = 0.68f, stiffness = 500f)
            ),
        exit = fadeOut(tween(140)) +
            slideOutVertically(
                animationSpec = tween(150),
                targetOffsetY = { it / 2 }
            ) +
            scaleOut(targetScale = 0.95f, animationSpec = tween(140)),
        modifier = Modifier.fillMaxSize()
    ) {
        val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .offset { IntOffset(0, dragY.roundToInt()) }
                    .clip(sheetShape)
                    .pointerInput(Unit) {
                        val dismissThreshold = 76.dp.toPx()
                        val touchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            var totalDy = 0f
                            var dragging = false
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                    ?: break
                                if (!change.pressed) break
                                val dy = change.position.y - change.previousPosition.y
                                totalDy += dy
                                if (!dragging && totalDy > touchSlop) {
                                    dragging = true
                                }
                                if (dragging) {
                                    change.consume()
                                    dragY = totalDy.coerceAtLeast(0f)
                                }
                            }
                            if (dragging && dragY >= dismissThreshold) {
                                dragY = 0f
                                onDismiss()
                            } else {
                                dragY = 0f
                            }
                        }
                    }
            ) {
                LiquidGlassBackdrop(
                    shape = sheetShape,
                    tintTop = tintTop,
                    tintBottom = tintBottom,
                    backdrop = backdrop,
                    blurDpOverride = 12f,
                    refractionOverride = 0.90f,
                    highDetailDispersion = false,
                    darkGlassMode = true,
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
                                .width(38.dp)
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.42f))
                        )
                        content()
                    }
                }
                LiquidGlassRimOverlay(
                    shape = sheetShape,
                    isDark = true,
                    strokeWidthDp = 1.4f,
                    modifier = Modifier.matchParentSize()
                )
            }
        }
    }
}

@Composable
private fun PlayerGlassTile(
    modifier: Modifier = Modifier,
    shape: RoundedCornerShape = RoundedCornerShape(18.dp),
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.16f),
                        Color.White.copy(alpha = 0.06f)
                    )
                )
            )
    ) {
        content()
        LiquidGlassRimOverlay(
            shape = shape,
            isDark = true,
            strokeWidthDp = 1.2f,
            modifier = Modifier.matchParentSize()
        )
    }
}

@Composable
private fun MusicPlayerMoreSheetContent(
    vm: GlimpseViewModel,
    details: AudioTrackDetails?,
    accentColor: Color,
    onDismiss: () -> Unit,
    onOpenRomanize: () -> Unit,
    onOpenSpeedPitch: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenMetadata: () -> Unit,
    onPickLrc: () -> Unit
) {
    val str = LocalAppStrings.current
    val track = vm.currentAudioTrack
    val ink = Color.White
    val muted = Color(0xB8FFFFFF)

    val sleepSubtitle = when {
        vm.stopAfterCurrentTrack -> str.endOfCurrentTrack
        vm.sleepTimerRemainingSec != null -> {
            val s = vm.sleepTimerRemainingSec ?: 0
            str.timeLeft(s / 60, s % 60)
        }
        else -> str.offLabel
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 8.dp)
    ) {
        Text(
            text = details?.title ?: (track?.name ?: str.nowPlaying),
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = details?.codecSummary?.ifEmpty { track?.ext?.uppercase().orEmpty() }.orEmpty(),
            fontSize = 12.sp,
            color = muted
        )

        Spacer(Modifier.height(4.dp))

        // 1. Background Play Toggle (stops on back by default when OFF)
        PlayerGlassTile(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Icon(BrokenIcons.PlayCircleOutline, contentDescription = null, tint = accentColor, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(str.backgroundPlay, fontWeight = FontWeight.SemiBold, color = ink, fontSize = 14.sp)
                    Text(
                        text = if (vm.bgPlayEnabled) str.bgPlayOnSub else str.bgPlayOffSub,
                        fontSize = 11.sp,
                        color = muted
                    )
                }
                Switch(
                    checked = vm.bgPlayEnabled,
                    onCheckedChange = { vm.toggleBackgroundPlay(it) }
                )
            }
        }

        // 2. Sleep Timer & Speed/Pitch
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            MoreMenuTile(
                icon = BrokenIcons.Timer,
                title = str.sleepTimer,
                subtitle = sleepSubtitle,
                accentColor = accentColor,
                onClick = onOpenSleepTimer,
                modifier = Modifier.weight(1f)
            )
            MoreMenuTile(
                icon = BrokenIcons.Speed,
                title = str.speedAndPitch,
                subtitle = String.format("%.2fx · %.2fx", vm.audioSpeed, vm.audioPitch),
                accentColor = accentColor,
                onClick = onOpenSpeedPitch,
                modifier = Modifier.weight(1f)
            )
        }

        // 3. Romanize lyrics & Metadata (plus Load .lrc when no lyrics)
        val hasLyrics = details?.lyrics != null && details.lyrics.lines.isNotEmpty()
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            MoreMenuTile(
                icon = BrokenIcons.ChatBubbleOutline,
                title = str.romanizeLyrics,
                subtitle = str.romanizeLabel(vm.settings.romanizeMode),
                accentColor = accentColor,
                onClick = onOpenRomanize,
                modifier = Modifier.weight(1f)
            )
            MoreMenuTile(
                icon = BrokenIcons.Info,
                title = str.metadataTitle,
                subtitle = details?.codecName ?: str.trackInfoFallback,
                accentColor = accentColor,
                onClick = onOpenMetadata,
                modifier = Modifier.weight(1f)
            )
        }
        if (!hasLyrics) {
            MoreMenuTile(
                icon = BrokenIcons.Add,
                title = str.loadLrc,
                subtitle = str.pickLrcSub,
                accentColor = accentColor,
                onClick = onPickLrc,
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 4. Lyrics Sync Offset Stepper
        PlayerGlassTile(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(str.lyricsSyncOffset, fontWeight = FontWeight.SemiBold, color = ink, fontSize = 14.sp)
                    Text(
                        text = str.offsetSeconds(vm.lyricsOffsetMs),
                        fontSize = 12.sp,
                        color = accentColor
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .clickable { vm.adjustLyricsOffset(-100L) }
                    ) {
                        Icon(BrokenIcons.Remove, contentDescription = str.delayLyricsDesc, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape)
                            .clickable { vm.adjustLyricsOffset(100L) }
                    ) {
                        Icon(BrokenIcons.Add, contentDescription = str.advanceLyricsDesc, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        // 5. Repeat Mode & Share Audio
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            MoreMenuTile(
                icon = if (vm.repeatMode == RepeatMode.One) BrokenIcons.RepeatOne else BrokenIcons.Repeat,
                title = str.loopMode,
                subtitle = str.repeatLabel(vm.repeatMode),
                accentColor = accentColor,
                onClick = { vm.cycleRepeatMode() },
                modifier = Modifier.weight(1f)
            )
            MoreMenuTile(
                icon = BrokenIcons.Share,
                title = str.shareAudio,
                subtitle = track?.let { formatBytes(it.size) }.orEmpty(),
                accentColor = accentColor,
                onClick = {
                    onDismiss()
                    track?.let { vm.shareItems(listOf(it)) }
                },
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun MoreMenuTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    PlayerGlassTile(
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(20.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White, maxLines = 1)
                Text(subtitle, fontSize = 11.sp, color = Color(0xB8FFFFFF), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun SpeedAndPitchDialog(
    speed: Float,
    pitch: Float,
    bgColor: Color,
    accentColor: Color,
    onChange: (Float, Float) -> Unit,
    onDismiss: () -> Unit
) {
    val str = LocalAppStrings.current
    MusicPlayerFontScope {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = bgColor.copy(alpha = 0.94f),
        modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(28.dp)),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text(str.speedAndPitch, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Column {
                    Row {
                        Text(str.playbackSpeed, color = Color.White, modifier = Modifier.weight(1f))
                        Text(String.format("%.2fx", speed), fontWeight = FontWeight.Bold, color = accentColor)
                    }
                    Slider(
                        value = speed,
                        onValueChange = { onChange(it, pitch) },
                        valueRange = 0.5f..2.0f
                    )
                }
                Column {
                    Row {
                        Text(str.pitchLabel, color = Color.White, modifier = Modifier.weight(1f))
                        Text(String.format("%.2fx", pitch), fontWeight = FontWeight.Bold, color = accentColor)
                    }
                    Slider(
                        value = pitch,
                        onValueChange = { onChange(speed, it) },
                        valueRange = 0.5f..2.0f
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(str.done, fontWeight = FontWeight.Bold, color = accentColor)
            }
        },
        dismissButton = {
            TextButton(onClick = { onChange(1.0f, 1.0f) }) {
                Text(str.resetSpeed, color = Color(0xB8FFFFFF))
            }
        }
    )
    }
}

@Composable
private fun SleepTimerDialog(
    remainingSec: Int?,
    stopAfterTrack: Boolean,
    bgColor: Color,
    accentColor: Color,
    onSelectMinutes: (Int?) -> Unit,
    onSelectEndOfTrack: () -> Unit,
    onDismiss: () -> Unit
) {
    val str = LocalAppStrings.current
    val options = listOf(10, 15, 30, 45, 60)
    MusicPlayerFontScope {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = bgColor.copy(alpha = 0.94f),
        modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(28.dp)),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = { Text(str.sleepTimer, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (remainingSec != null) {
                    Text(
                        text = str.activeRemaining(remainingSec / 60, remainingSec % 60),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor
                    )
                } else if (stopAfterTrack) {
                    Text(
                        text = str.activeStopsEndTrack,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor
                    )
                }

                options.forEach { mins ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.11f))
                            .clickable { onSelectMinutes(mins) }
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(str.minutesLabel(mins), fontWeight = FontWeight.SemiBold, color = Color.White)
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (stopAfterTrack) accentColor.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.11f))
                        .clickable(onClick = onSelectEndOfTrack)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(str.endOfCurrentTrack, fontWeight = FontWeight.SemiBold, color = if (stopAfterTrack) accentColor else Color.White)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(str.close, fontWeight = FontWeight.Bold, color = accentColor)
            }
        },
        dismissButton = {
            if (remainingSec != null || stopAfterTrack) {
                TextButton(onClick = { onSelectMinutes(null) }) {
                    Text(str.turnOff, color = Color(0xFFE5484D))
                }
            }
        }
    )
    }
}

@Composable
private fun AudioMetadataDialog(
    item: FileItem,
    details: AudioTrackDetails?,
    artwork: Bitmap?,
    bgColor: Color,
    accentColor: Color,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    val str = LocalAppStrings.current
    val lyricsSummary = when {
        details?.lyrics != null && details.lyrics.hasWordSync -> str.lyricsWordSync(details.lyrics.lines.size)
        details?.lyrics != null && details.lyrics.isSynced -> str.lyricsSynced(details.lyrics.sourceLabel, details.lyrics.lines.size)
        details?.lyrics != null -> str.lyricsPlain(details.lyrics.sourceLabel, details.lyrics.lines.size)
        details?.rawEmbeddedLyrics?.isNotBlank() == true -> str.lyricsEmbedded(details.rawEmbeddedLyrics.lines().size)
        else -> str.noneLabel
    }
    val rows = buildList {
        add(str.fieldTitle to (details?.title ?: item.name))
        add(str.fieldArtist to (details?.artist ?: str.unknownLabel))
        add(str.fieldAlbum to (details?.album ?: str.unknownLabel))
        if (!details?.albumArtist.isNullOrEmpty()) add(str.fieldAlbumArtist to details!!.albumArtist)
        add(str.fieldYear to (details?.year?.ifEmpty { "—" } ?: "—"))
        if (!details?.genre.isNullOrEmpty()) add(str.fieldGenre to details!!.genre)
        if (!details?.trackNumber.isNullOrEmpty()) add(str.fieldTrackNum to details!!.trackNumber)
        if (!details?.discNumber.isNullOrEmpty()) add(str.fieldDiscNum to details!!.discNumber)
        if (!details?.composer.isNullOrEmpty()) add(str.fieldComposer to details!!.composer)
        if (!details?.comment.isNullOrEmpty()) add(str.fieldComment to details!!.comment)
        add(str.fieldLyrics to lyricsSummary)
        add(str.fieldFormat to (details?.codecSummary?.ifEmpty { item.ext.uppercase() } ?: item.ext.uppercase()))
        add(str.fieldDuration to formatTrackTime(details?.durationMs ?: 0L))
        add(str.fieldFileSize to formatBytes(item.size))
        add(str.fieldLocation to (item.pathSegments.joinToString("/").ifEmpty { str.internalStorage }))
    }

    MusicPlayerFontScope {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = bgColor.copy(alpha = 0.94f),
        modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(28.dp)),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(str.audioMetadataTitle, fontWeight = FontWeight.Bold)
                val editInteraction = remember { MutableInteractionSource() }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .springPress(editInteraction, 0.88f)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.22f))
                        .border(1.dp, accentColor.copy(alpha = 0.65f), CircleShape)
                        .clickable(interactionSource = editInteraction, indication = null, onClick = onEdit)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = BrokenIcons.Edit,
                        contentDescription = str.editMetadata,
                        tint = accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = str.edit,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = accentColor
                    )
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.08f))
                        .padding(10.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.14f))
                    ) {
                        if (artwork != null && !artwork.isRecycled) {
                            Image(
                                bitmap = artwork.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(BrokenIcons.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = details?.title ?: item.name,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = details?.artist ?: str.unknownArtist,
                            fontSize = 12.sp,
                            color = Color(0xB8FFFFFF),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { (k, v) ->
                        Row(verticalAlignment = Alignment.Top) {
                            Text(
                                text = k,
                                fontSize = 12.sp,
                                color = Color(0xB8FFFFFF),
                                modifier = Modifier.width(84.dp)
                            )
                            Text(
                                text = v,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White,
                                maxLines = if (k == str.fieldLyrics || k == str.fieldLocation || k == str.fieldComment) 3 else 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onEdit) {
                Text(str.editTags, fontWeight = FontWeight.SemiBold, color = accentColor)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(str.close, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    )
    }
}

@Composable
private fun AudioMetadataEditorDialog(
    item: FileItem,
    vm: GlimpseViewModel,
    fallbackArtwork: Bitmap?,
    bgColor: Color,
    accentColor: Color,
    accentContentColor: Color,
    onDismiss: () -> Unit
) {
    val str = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    var isLoadingTags by remember { mutableStateOf(true) }
    var title by remember { mutableStateOf("") }
    var artist by remember { mutableStateOf("") }
    var album by remember { mutableStateOf("") }
    var albumArtist by remember { mutableStateOf("") }
    var year by remember { mutableStateOf("") }
    var genre by remember { mutableStateOf("") }
    var trackNumber by remember { mutableStateOf("") }
    var discNumber by remember { mutableStateOf("") }
    var composer by remember { mutableStateOf("") }
    var comment by remember { mutableStateOf("") }
    var lyricsText by remember { mutableStateOf("") }
    var coverBytes by remember { mutableStateOf<ByteArray?>(null) }
    var coverMime by remember { mutableStateOf("image/jpeg") }

    LaunchedEffect(item.fullRelativePath) {
        isLoadingTags = true
        val loaded = vm.loadEditableAudioMetadata(item)
        title = loaded.title
        artist = loaded.artist
        album = loaded.album
        albumArtist = loaded.albumArtist
        year = loaded.year
        genre = loaded.genre
        trackNumber = loaded.trackNumber
        discNumber = loaded.discNumber
        composer = loaded.composer
        comment = loaded.comment
        lyricsText = loaded.lyrics
        coverBytes = loaded.coverBytes
        coverMime = loaded.coverMime
        isLoadingTags = false
    }

    val coverPreviewBmp = remember(coverBytes) {
        coverBytes?.takeIf { it.isNotEmpty() }?.let { bytes ->
            try {
                val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                var s = 1
                while (bounds.outWidth / (s * 2) >= 240 && bounds.outHeight / (s * 2) >= 240) s *= 2
                opts.inSampleSize = s
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
            } catch (_: Exception) {
                null
            }
        }
    }

    val coverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = vm.readImageBytesFromUri(uri)
                if (bytes != null && bytes.isNotEmpty()) {
                    coverBytes = bytes
                    coverMime = if (bytes.size >= 4 &&
                        bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() &&
                        bytes[2] == 0x4E.toByte() && bytes[3] == 0x47.toByte()
                    ) "image/png" else "image/jpeg"
                } else {
                    vm.showToast(str.toastCouldNotLoadImage)
                }
            }
        }
    }

    val lyricsPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val txt = vm.readLyricsTextFromUri(uri)
                if (!txt.isNullOrBlank()) {
                    lyricsText = txt
                    vm.showToast(str.toastLoadedLyricsEditor)
                } else {
                    vm.showToast(str.toastCouldNotReadLyricsFile)
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (!vm.isSavingAudioMetadata) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        MusicPlayerFontScope {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.94f)
                    .heightIn(max = 720.dp)
                    .imePadding()
                    .clip(RoundedCornerShape(28.dp))
                    .background(bgColor.copy(alpha = 0.97f))
                    .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(28.dp))
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                // Top Bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val closeInteraction = remember { MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .springPress(closeInteraction, 0.86f)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable(
                                interactionSource = closeInteraction,
                                indication = null,
                                enabled = !vm.isSavingAudioMetadata,
                                onClick = onDismiss
                            )
                    ) {
                        Icon(BrokenIcons.Close, contentDescription = str.cancel, tint = Color.White, modifier = Modifier.size(18.dp))
                    }

                    Text(
                        text = str.editMetadata,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        modifier = Modifier.weight(1f)
                    )

                    val saveInteraction = remember { MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .springPress(saveInteraction, 0.90f)
                            .clip(CircleShape)
                            .background(if (vm.isSavingAudioMetadata || isLoadingTags) Color.White.copy(alpha = 0.22f) else accentColor)
                            .clickable(
                                interactionSource = saveInteraction,
                                indication = null,
                                enabled = !vm.isSavingAudioMetadata && !isLoadingTags
                            ) {
                                vm.saveAudioMetadata(
                                    item = item,
                                    meta = EditableAudioMetadata(
                                        title = title,
                                        artist = artist,
                                        album = album,
                                        albumArtist = albumArtist,
                                        year = year,
                                        genre = genre,
                                        trackNumber = trackNumber,
                                        discNumber = discNumber,
                                        composer = composer,
                                        comment = comment,
                                        lyrics = lyricsText,
                                        coverBytes = coverBytes,
                                        coverMime = coverMime
                                    )
                                ) { ok, _ ->
                                    if (ok) onDismiss()
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = if (vm.isSavingAudioMetadata) str.saving else str.save,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (vm.isSavingAudioMetadata || isLoadingTags) Color.White else accentContentColor
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                if (isLoadingTags) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                    ) {
                        Text(str.loadingTags, fontSize = 14.sp, color = Color(0xB8FFFFFF))
                    }
                } else {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(11.dp),
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    ) {
                        // 1. Cover Art Editor Card
                        @OptIn(ExperimentalLayoutApi::class)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White.copy(alpha = 0.09f))
                                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                                .padding(12.dp)
                        ) {
                            val previewClickInteraction = remember { MutableInteractionSource() }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(84.dp)
                                    .springPress(previewClickInteraction, 0.93f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                                    .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                                    .clickable(interactionSource = previewClickInteraction, indication = null) {
                                        coverPicker.launch("image/*")
                                    }
                            ) {
                                val shownBmp = coverPreviewBmp ?: if (coverBytes != null) fallbackArtwork else null
                                if (shownBmp != null && !shownBmp.isRecycled) {
                                    Image(
                                        bitmap = shownBmp.asImageBitmap(),
                                        contentDescription = str.coverPreviewDesc,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(
                                        imageVector = BrokenIcons.MusicNote,
                                        contentDescription = null,
                                        tint = Color(0x99FFFFFF),
                                        modifier = Modifier.size(32.dp)
                                    )
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(5.dp)
                                        .size(24.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xB80A0F1A))
                                        .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                                ) {
                                    Icon(
                                        imageVector = BrokenIcons.Edit,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            }

                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = str.coverArtwork,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = coverBytes?.let { "${formatBytes(it.size.toLong())} · ${coverMime.substringAfter('/').uppercase()}" }
                                        ?: str.noEmbeddedCover,
                                    fontSize = 11.5.sp,
                                    color = Color(0xB8FFFFFF),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    val pickCoverInteraction = remember { MutableInteractionSource() }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                        modifier = Modifier
                                            .springPress(pickCoverInteraction, 0.89f)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.16f))
                                            .border(1.dp, Color.White.copy(alpha = 0.34f), CircleShape)
                                            .clickable(interactionSource = pickCoverInteraction, indication = null) {
                                                coverPicker.launch("image/*")
                                            }
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Icon(BrokenIcons.Image, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                                        Text(
                                            text = str.change,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }

                                    if (coverBytes != null) {
                                        val rmCoverInteraction = remember { MutableInteractionSource() }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            modifier = Modifier
                                                .springPress(rmCoverInteraction, 0.89f)
                                                .clip(CircleShape)
                                                .background(Color(0x36E5484D))
                                                .border(1.dp, Color(0x70FF8589), CircleShape)
                                                .clickable(interactionSource = rmCoverInteraction, indication = null) {
                                                    coverBytes = null
                                                }
                                                .padding(horizontal = 12.dp, vertical = 7.dp)
                                        ) {
                                            Icon(BrokenIcons.Delete, contentDescription = null, tint = Color(0xFFFF9A9E), modifier = Modifier.size(14.dp))
                                            Text(
                                                text = str.remove,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFFFF9A9E),
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // 2. All Metadata Tag Fields
                        GlassMetaTextField(
                            label = str.fieldTitle,
                            value = title,
                            onValueChange = { title = it },
                            accentColor = accentColor,
                            placeholder = str.phTrackTitle
                        )
                        GlassMetaTextField(
                            label = str.fieldArtist,
                            value = artist,
                            onValueChange = { artist = it },
                            accentColor = accentColor,
                            placeholder = str.phArtistName
                        )
                        GlassMetaTextField(
                            label = str.fieldAlbum,
                            value = album,
                            onValueChange = { album = it },
                            accentColor = accentColor,
                            placeholder = str.phAlbumName
                        )
                        GlassMetaTextField(
                            label = str.fieldAlbumArtist,
                            value = albumArtist,
                            onValueChange = { albumArtist = it },
                            accentColor = accentColor,
                            placeholder = str.phAlbumArtist
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            GlassMetaTextField(
                                label = str.fieldYear,
                                value = year,
                                onValueChange = { year = it.take(10) },
                                accentColor = accentColor,
                                placeholder = "2026",
                                modifier = Modifier.weight(0.85f)
                            )
                            GlassMetaTextField(
                                label = str.fieldGenre,
                                value = genre,
                                onValueChange = { genre = it },
                                accentColor = accentColor,
                                placeholder = str.phGenre,
                                modifier = Modifier.weight(1.25f)
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            GlassMetaTextField(
                                label = str.fieldTrackNum,
                                value = trackNumber,
                                onValueChange = { trackNumber = it },
                                accentColor = accentColor,
                                placeholder = str.phTrackNum,
                                modifier = Modifier.weight(1f)
                            )
                            GlassMetaTextField(
                                label = str.fieldDiscNum,
                                value = discNumber,
                                onValueChange = { discNumber = it },
                                accentColor = accentColor,
                                placeholder = str.phDiscNum,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        GlassMetaTextField(
                            label = str.fieldComposer,
                            value = composer,
                            onValueChange = { composer = it },
                            accentColor = accentColor,
                            placeholder = str.phComposer
                        )

                        GlassMetaTextField(
                            label = str.fieldComment,
                            value = comment,
                            onValueChange = { comment = it },
                            accentColor = accentColor,
                            placeholder = str.phComment,
                            singleLine = false,
                            maxLines = 3
                        )

                        // 3. Embedded Lyrics Editor
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = str.embeddedLyricsLabel,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color(0xCCFFFFFF)
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    val importInteraction = remember { MutableInteractionSource() }
                                    Box(
                                        modifier = Modifier
                                            .springPress(importInteraction, 0.89f)
                                            .clip(CircleShape)
                                            .background(accentColor.copy(alpha = 0.22f))
                                            .border(1.dp, accentColor.copy(alpha = 0.60f), CircleShape)
                                            .clickable(interactionSource = importInteraction, indication = null) {
                                                lyricsPicker.launch(arrayOf("*/*"))
                                            }
                                            .padding(horizontal = 10.dp, vertical = 4.dp)
                                    ) {
                                        Text(str.importLrc, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = accentColor)
                                    }

                                    if (lyricsText.isNotEmpty()) {
                                        val clearLrcInteraction = remember { MutableInteractionSource() }
                                        Box(
                                            modifier = Modifier
                                                .springPress(clearLrcInteraction, 0.89f)
                                                .clip(CircleShape)
                                                .background(Color.White.copy(alpha = 0.14f))
                                                .clickable(interactionSource = clearLrcInteraction, indication = null) {
                                                    lyricsText = ""
                                                }
                                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                        ) {
                                            Text(str.clear, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xCCFFFFFF))
                                        }
                                    }
                                }
                            }

                            GlassMetaTextField(
                                label = "",
                                value = lyricsText,
                                onValueChange = { lyricsText = it },
                                accentColor = accentColor,
                                placeholder = str.phLyrics,
                                singleLine = false,
                                minLines = 5,
                                maxLines = 12
                            )
                        }

                        Spacer(Modifier.height(4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun GlassMetaTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    accentColor: Color,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        if (label.isNotEmpty()) {
            Text(
                text = label,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xB8FFFFFF)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.10f))
                .border(
                    width = 1.dp,
                    color = if (value.isNotEmpty()) accentColor.copy(alpha = 0.48f) else Color.White.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    fontSize = 13.sp,
                    color = Color(0x66FFFFFF),
                    maxLines = if (singleLine) 1 else 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = TextStyle(
                    color = Color.White,
                    fontSize = 13.5.sp,
                    fontFamily = GlimpseFontFamily,
                    lineHeight = 19.sp
                ),
                singleLine = singleLine,
                minLines = minLines,
                maxLines = maxLines,
                cursorBrush = SolidColor(accentColor),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun MiniMusicPlayerDisc(
    vm: GlimpseViewModel,
    isHoldingTitle: Boolean,
    onHoldingChange: (Boolean) -> Unit,
    onOpenPlayer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    val track = vm.currentAudioTrack ?: return
    val artwork = vm.currentAudioArt
    val scope = rememberCoroutineScope()

    val rawPalette = remember(artwork, vm.settings.accentHue) {
        extractAlbumPalette(artwork, vm.settings.accentHue)
    }
    val progressRingColor by animateColorAsState(
        targetValue = rawPalette.playButtonFill,
        animationSpec = tween(400),
        label = "miniRingColor"
    )

    val safeDuration = vm.audioDurationMs.coerceAtLeast(1L)
    val progress = (vm.audioPositionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    val discSize = 58.dp * m.scale
    val ringStrokeDp = 3.dp * m.scale
    val innerPadDp = 4.5.dp * m.scale

    val dragAnimX = remember { Animatable(0f) }
    val dragAnimY = remember { Animatable(0f) }
    val touchScale = remember { Animatable(1f) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .offset {
                IntOffset(
                    x = (dragAnimX.value * 0.35f).roundToInt(),
                    y = (dragAnimY.value * 0.45f).roundToInt()
                )
            }
            .graphicsLayer {
                scaleX = touchScale.value
                scaleY = touchScale.value
            }
            .size(discSize)
            .shadow(14.dp, CircleShape, ambientColor = p.shadowColor, spotColor = p.shadowColor)
            .clip(CircleShape)
            .background(rawPalette.baseBg)
            .pointerInput(track.fullRelativePath) {
                val swipeThresholdPx = 24.dp.toPx()
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var isDragging = false
                    var holdTriggered = false

                    scope.launch {
                        touchScale.animateTo(0.88f, spring(dampingRatio = 0.46f, stiffness = 1050f))
                    }

                    val holdJob = scope.launch {
                        delay(200L)
                        if (!isDragging) {
                            holdTriggered = true
                            onHoldingChange(true)
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) {
                                break
                            }
                            val delta = change.position - change.previousPosition
                            totalDx += delta.x
                            totalDy += delta.y

                            if (!isDragging && kotlin.math.hypot(totalDx, totalDy) > touchSlop) {
                                isDragging = true
                                holdJob.cancel()
                                if (holdTriggered) {
                                    holdTriggered = false
                                    onHoldingChange(false)
                                }
                            }
                            if (isDragging) {
                                change.consume()
                                scope.launch {
                                    dragAnimX.snapTo(totalDx.coerceIn(-140f, 140f))
                                    dragAnimY.snapTo(totalDy.coerceIn(-140f, 140f))
                                }
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        if (holdTriggered) {
                            onHoldingChange(false)
                        }
                        scope.launch {
                            touchScale.animateTo(1f, spring(dampingRatio = 0.34f, stiffness = 520f))
                        }
                        scope.launch {
                            dragAnimX.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 480f))
                        }
                        scope.launch {
                            dragAnimY.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 480f))
                        }
                    }

                    val finalDx = totalDx
                    val finalDy = totalDy

                    if (isDragging) {
                        val absDx = kotlin.math.abs(finalDx)
                        val absDy = kotlin.math.abs(finalDy)
                        when {
                            absDx > absDy && absDx > swipeThresholdPx -> {
                                // Horizontal swipe -> Previous (right) / Next (left) song in queue
                                if (finalDx < 0f) {
                                    vm.skipToNextTrack()
                                } else {
                                    vm.skipToPreviousTrack(forcePrevious = true)
                                }
                            }
                            absDy > swipeThresholdPx -> {
                                if (finalDy > 0f) {
                                    // Swiped down -> dismiss / stop playback
                                    vm.stopAndReleaseAudio()
                                } else {
                                    // Swiped up -> open main Music Player
                                    onOpenPlayer()
                                }
                            }
                        }
                    } else if (!holdTriggered) {
                        // Quick tap -> toggle Play / Pause
                        vm.toggleAudioPlayPause()
                    }
                }
            }
    ) {
        // 1. Circular Album Cover Art (or fallback icon)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadDp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(rawPalette.meshColor1, rawPalette.meshColor3)
                    )
                )
        ) {
            if (artwork != null && !artwork.isRecycled) {
                Image(
                    bitmap = artwork.asImageBitmap(),
                    contentDescription = track.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = BrokenIcons.MusicNote,
                    contentDescription = null,
                    tint = progressRingColor,
                    modifier = Modifier.size(22.dp * m.scale)
                )
            }

            // Subtle paused indicator overlay so state is clear at a glance
            if (!vm.isAudioPlaying) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.38f))
                ) {
                    Icon(
                        imageVector = BrokenIcons.PlayArrow,
                        contentDescription = str.pausedDesc,
                        tint = progressRingColor,
                        modifier = Modifier.size(20.dp * m.scale)
                    )
                }
            }
        }

        // 2. Live Progress Outline Ring in Cover's Dominant Play/Pause Color
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = ringStrokeDp.toPx()
            val inset = strokePx / 2f
            val arcSize = androidx.compose.ui.geometry.Size(
                width = (size.width - strokePx).coerceAtLeast(1f),
                height = (size.height - strokePx).coerceAtLeast(1f)
            )
            // Subtle background track ring
            drawArc(
                color = Color.White.copy(alpha = 0.22f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            // Live playback progress arc
            if (progress > 0f) {
                drawArc(
                    color = progressRingColor,
                    startAngle = -90f,
                    sweepAngle = 360f * progress,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
fun MiniMusicTitleBadge(
    vm: GlimpseViewModel,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    val track = vm.currentAudioTrack ?: return
    val details = vm.currentAudioDetails
    val titleText = details?.title ?: track.name.substringBeforeLast('.', track.name)

    MusicPlayerFontScope {
        GlassCard(
            shape = CircleShape,
            useSceneBackdrop = true,
            highDetailDispersion = false,
            modifier = modifier.height(58.dp * m.scale)
        ) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 18.dp)
            ) {
                Text(
                    text = titleText,
                    fontSize = (15f * m.fontScale).sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.3).sp,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun MiniArchiveProgressDisc(
    vm: GlimpseViewModel,
    onHoldingChange: (Boolean) -> Unit,
    onOpenProgress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val state = vm.archiveProgress ?: return
    val scope = rememberCoroutineScope()

    val archiveAccent = Color(0xFFE8960F)
    val progress = state.fraction.coerceIn(0.03f, 1f)

    val discSize = 58.dp * m.scale
    val ringStrokeDp = 3.dp * m.scale
    val innerPadDp = 4.5.dp * m.scale

    val dragAnimY = remember { Animatable(0f) }
    val touchScale = remember { Animatable(1f) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .offset { IntOffset(x = 0, y = (dragAnimY.value * 0.45f).roundToInt()) }
            .graphicsLayer {
                scaleX = touchScale.value
                scaleY = touchScale.value
            }
            .size(discSize)
            .shadow(14.dp, CircleShape, ambientColor = p.shadowColor, spotColor = p.shadowColor)
            .clip(CircleShape)
            .background(Color(0xFF1A140C))
            .pointerInput(state.title, state.isCompress) {
                val swipeThresholdPx = 24.dp.toPx()
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var isDragging = false
                    var holdTriggered = false

                    scope.launch {
                        touchScale.animateTo(0.88f, spring(dampingRatio = 0.46f, stiffness = 1050f))
                    }

                    val holdJob = scope.launch {
                        delay(200L)
                        if (!isDragging) {
                            holdTriggered = true
                            onHoldingChange(true)
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) break
                            val delta = change.position - change.previousPosition
                            totalDx += delta.x
                            totalDy += delta.y

                            if (!isDragging && kotlin.math.hypot(totalDx, totalDy) > touchSlop) {
                                isDragging = true
                                holdJob.cancel()
                                if (holdTriggered) {
                                    holdTriggered = false
                                    onHoldingChange(false)
                                }
                            }
                            if (isDragging) {
                                change.consume()
                                // Swipe up only (no swipe down or left/right actions)
                                scope.launch {
                                    dragAnimY.snapTo(totalDy.coerceIn(-140f, 0f))
                                }
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        if (holdTriggered) {
                            onHoldingChange(false)
                        }
                        scope.launch {
                            touchScale.animateTo(1f, spring(dampingRatio = 0.34f, stiffness = 520f))
                        }
                        scope.launch {
                            dragAnimY.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 480f))
                        }
                    }

                    if (isDragging) {
                        val absDx = kotlin.math.abs(totalDx)
                        val absDy = kotlin.math.abs(totalDy)
                        if (absDy > absDx && totalDy < -swipeThresholdPx) {
                            onOpenProgress()
                        }
                    } else if (!holdTriggered) {
                        onOpenProgress()
                    }
                }
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadDp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF281D0D),
                            archiveAccent.copy(alpha = 0.24f)
                        )
                    )
                )
        ) {
            Icon(
                imageVector = BrokenIcons.Archive,
                contentDescription = state.title,
                tint = archiveAccent,
                modifier = Modifier.size(22.dp * m.scale)
            )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = ringStrokeDp.toPx()
            val inset = strokePx / 2f
            val arcSize = androidx.compose.ui.geometry.Size(
                width = (size.width - strokePx).coerceAtLeast(1f),
                height = (size.height - strokePx).coerceAtLeast(1f)
            )
            drawArc(
                color = Color.White.copy(alpha = 0.22f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = archiveAccent,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun MiniArchiveStatusBadge(
    vm: GlimpseViewModel,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    val state = vm.archiveProgress ?: return
    val pct = (state.fraction * 100f).roundToInt().coerceIn(0, 100)
    val actionWord = if (state.isCompress) str.compressingShort else str.extractingShort

    GlassCard(
        shape = CircleShape,
        useSceneBackdrop = true,
        highDetailDispersion = false,
        modifier = modifier.height(58.dp * m.scale)
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = "$actionWord · $pct%",
                fontSize = (12f * m.fontScale).sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFFE8960F),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = state.title,
                fontSize = (13f * m.fontScale).sp,
                fontWeight = FontWeight.SemiBold,
                color = p.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun MiniUpdateDisc(
    vm: GlimpseViewModel,
    onHoldingChange: (Boolean) -> Unit,
    onOpenUpdate: () -> Unit,
    onIgnore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val rel = vm.latestRelease ?: return
    val scope = rememberCoroutineScope()

    val updateAccent = p.accent
    val progress = if (vm.isDownloadingUpdate) {
        vm.updateDownloadProgress.coerceIn(0.04f, 1f)
    } else {
        1f
    }

    val discSize = 58.dp * m.scale
    val ringStrokeDp = 3.dp * m.scale
    val innerPadDp = 4.5.dp * m.scale

    val dragAnimY = remember { Animatable(0f) }
    val touchScale = remember { Animatable(1f) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .offset { IntOffset(x = 0, y = (dragAnimY.value * 0.45f).roundToInt()) }
            .graphicsLayer {
                scaleX = touchScale.value
                scaleY = touchScale.value
            }
            .size(discSize)
            .shadow(14.dp, CircleShape, ambientColor = p.shadowColor, spotColor = p.shadowColor)
            .clip(CircleShape)
            .background(if (p.isDark) Color(0xFF0E1624) else Color(0xFFEFF4FB))
            .pointerInput(rel.tagName) {
                val swipeThresholdPx = 24.dp.toPx()
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    var totalDx = 0f
                    var totalDy = 0f
                    var isDragging = false
                    var holdTriggered = false

                    scope.launch {
                        touchScale.animateTo(0.88f, spring(dampingRatio = 0.46f, stiffness = 1050f))
                    }

                    val holdJob = scope.launch {
                        delay(200L)
                        if (!isDragging) {
                            holdTriggered = true
                            onHoldingChange(true)
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                                ?: break
                            if (!change.pressed) break
                            val delta = change.position - change.previousPosition
                            totalDx += delta.x
                            totalDy += delta.y

                            if (!isDragging && kotlin.math.hypot(totalDx, totalDy) > touchSlop) {
                                isDragging = true
                                holdJob.cancel()
                                if (holdTriggered) {
                                    holdTriggered = false
                                    onHoldingChange(false)
                                }
                            }
                            if (isDragging) {
                                change.consume()
                                // Vertical swipe only (up to open, down to ignore; no left/right actions)
                                scope.launch {
                                    dragAnimY.snapTo(totalDy.coerceIn(-140f, 140f))
                                }
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        if (holdTriggered) {
                            onHoldingChange(false)
                        }
                        scope.launch {
                            touchScale.animateTo(1f, spring(dampingRatio = 0.34f, stiffness = 520f))
                        }
                        scope.launch {
                            dragAnimY.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 480f))
                        }
                    }

                    if (isDragging) {
                        val absDx = kotlin.math.abs(totalDx)
                        val absDy = kotlin.math.abs(totalDy)
                        if (absDy > absDx) {
                            when {
                                totalDy < -swipeThresholdPx -> onOpenUpdate()
                                totalDy > swipeThresholdPx -> onIgnore()
                            }
                        }
                    } else if (!holdTriggered) {
                        onOpenUpdate()
                    }
                }
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadDp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        listOf(
                            if (p.isDark) Color(0xFF152236) else Color.White,
                            updateAccent.copy(alpha = if (p.isDark) 0.28f else 0.20f)
                        )
                    )
                )
        ) {
            Icon(
                imageVector = BrokenIcons.Download,
                contentDescription = rel.tagName,
                tint = updateAccent,
                modifier = Modifier.size(22.dp * m.scale)
            )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = ringStrokeDp.toPx()
            val inset = strokePx / 2f
            val arcSize = androidx.compose.ui.geometry.Size(
                width = (size.width - strokePx).coerceAtLeast(1f),
                height = (size.height - strokePx).coerceAtLeast(1f)
            )
            drawArc(
                color = (if (p.isDark) Color.White else updateAccent).copy(alpha = 0.22f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = updateAccent,
                startAngle = -90f,
                sweepAngle = 360f * progress,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
    }
}

@Composable
fun MiniUpdateStatusBadge(
    vm: GlimpseViewModel,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    val rel = vm.latestRelease ?: return
    val pct = (vm.updateDownloadProgress * 100f).roundToInt().coerceIn(0, 100)

    GlassCard(
        shape = CircleShape,
        useSceneBackdrop = true,
        highDetailDispersion = false,
        modifier = modifier.height(58.dp * m.scale)
    ) {
        Column(
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxHeight()
                .padding(horizontal = 16.dp)
        ) {
            Text(
                text = if (vm.isDownloadingUpdate) "${str.downloading} · $pct%" else str.updateAvailable,
                fontSize = (12f * m.fontScale).sp,
                fontWeight = FontWeight.Bold,
                color = p.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Glimpse ${rel.tagName}",
                fontSize = (13f * m.fontScale).sp,
                fontWeight = FontWeight.SemiBold,
                color = p.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

fun formatTrackTime(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        String.format("%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format("%d:%02d", mins, secs)
    }
}

@Composable
internal fun RomanizeOptionsContent(
    currentMode: RomanizeMode,
    inkColor: Color,
    mutedColor: Color,
    accentColor: Color,
    selectedBg: Color,
    onSelectMode: (RomanizeMode) -> Unit
) {
    val str = LocalAppStrings.current
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 8.dp)
        ) {
            Text(
                text = str.romanizeLyrics,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = inkColor
            )
            Icon(
                imageVector = BrokenIcons.Info,
                contentDescription = str.romanizeInfoDesc,
                tint = mutedColor,
                modifier = Modifier.size(18.dp)
            )
        }

        RomanizeMode.entries.forEach { mode ->
            val selected = mode == currentMode
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) selectedBg else Color.Transparent)
                    .clickable { onSelectMode(mode) }
                    .padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Text(
                    text = str.romanizeLabel(mode),
                    fontSize = 15.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) accentColor else inkColor,
                    modifier = Modifier.weight(1f)
                )
                if (selected) {
                    Icon(
                        imageVector = BrokenIcons.Check,
                        contentDescription = str.selectedLabel,
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun RomanizeLyricsBottomSheet(
    currentMode: RomanizeMode,
    onSelectMode: (RomanizeMode) -> Unit,
    onDismiss: () -> Unit,
    useMusicPlayerFont: Boolean = true
) {
    val p = LocalGlimpsePalette.current
    val sheetBody: @Composable () -> Unit = {
        FrostedGlassBottomSheet(onDismissRequest = onDismiss) {
            RomanizeOptionsContent(
                currentMode = currentMode,
                inkColor = p.ink,
                mutedColor = p.muted,
                accentColor = p.accent,
                selectedBg = p.accentSoft,
                onSelectMode = onSelectMode
            )
        }
    }

    if (useMusicPlayerFont) {
        MusicPlayerFontScope { sheetBody() }
    } else {
        sheetBody()
    }
}

@Composable
private fun MusicPlayerFontScope(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MaterialTheme.colorScheme,
        typography = MusicPlayerTypography
    ) {
        ProvideTextStyle(
            value = TextStyle(
                fontFamily = GlimpseFontFamily,
                letterSpacing = (-0.42).sp
            ),
            content = content
        )
    }
}

@Composable
private fun InstrumentalBreakDots(
    progress: Float,
    isActive: Boolean,
    isPast: Boolean,
    dotSize: Dp,
    spacing: Dp,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        modifier = modifier
    ) {
        for (i in 0..2) {
            val segStart = i / 3f
            val segEnd = (i + 1) / 3f
            val dotProgress = if (isActive) {
                ((clamped - segStart) / (segEnd - segStart)).coerceIn(0f, 1f)
            } else {
                0f
            }
            val dotAlpha = when {
                isActive -> 0.30f + 0.70f * dotProgress
                isPast -> 0.24f
                else -> 0.36f
            }
            val dotScale = if (isActive) (0.84f + 0.26f * dotProgress) else 0.90f

            Canvas(
                modifier = Modifier.size(dotSize * 1.25f)
            ) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val baseRadius = (dotSize.toPx() / 2f) * dotScale
                if (isActive && dotProgress > 0.08f) {
                    val glowRadius = baseRadius * 2.15f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.45f * dotProgress),
                                Color.Transparent
                            ),
                            center = center,
                            radius = glowRadius
                        ),
                        radius = glowRadius,
                        center = center
                    )
                }
                drawCircle(
                    color = Color.White.copy(alpha = dotAlpha),
                    radius = baseRadius,
                    center = center
                )
            }
        }
    }
}

