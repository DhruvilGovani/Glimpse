package com.glimpse.files.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.launch
import com.glimpse.files.data.AppStrings
import com.glimpse.files.data.FileCategory
import com.glimpse.files.data.FileItem
import com.glimpse.files.data.HomeShortcutKey
import com.glimpse.files.data.ROOT_PATH_SENTINEL
import com.glimpse.files.data.formatLargeFileThreshold

private data class ShortcutTileSpec(
    val shortcutKey: HomeShortcutKey,
    val label: String,
    val icon: ImageVector,
    val color: Color
)

private fun shortcutSpecFor(key: HomeShortcutKey, str: AppStrings): ShortcutTileSpec = when (key) {
    HomeShortcutKey.Images -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.Image, Color(0xFF17B88A))
    HomeShortcutKey.Videos -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.VideoFile, Color(0xFFF0457F))
    HomeShortcutKey.Apks -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.Android, Color(0xFF7B61FF))
    HomeShortcutKey.Archives -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.Archive, Color(0xFFE8960F))
    HomeShortcutKey.Downloads -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.Download, Color(0xFF2A8CF0))
    HomeShortcutKey.Documents -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.Description, Color(0xFF9B5DE5))
    HomeShortcutKey.Audio -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.AudioFile, Color(0xFF12A8C4))
    HomeShortcutKey.More -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.MoreHoriz, Color(0xFF6B7A90))
    HomeShortcutKey.RecycleBin -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.Delete, Color(0xFFE8590C))
    HomeShortcutKey.FtpServer -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.Wifi, Color(0xFF17B88A))
    HomeShortcutKey.WebShare -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.Lock, Color(0xFF0EA5E9))
    HomeShortcutKey.LargeFiles -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.Storage, Color(0xFFF0457F))
    HomeShortcutKey.ThisWeek -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.Schedule, Color(0xFF2A8CF0))
    HomeShortcutKey.Compress -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.Folder, Color(0xFF7B61FF))
    HomeShortcutKey.Recent -> ShortcutTileSpec(key, str.shortcutLabel(key), BrokenIcons.History, Color(0xFF38BDF8))
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeTabContent(
    vm: GlimpseViewModel,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    val info = vm.storageInfo
    val usedGb = info?.let { it.usedBytes / 1_000_000_000.0 } ?: 0.0
    val freeGb = info?.let { it.freeBytes / 1_000_000_000.0 } ?: 0.0
    val totalGb = info?.let { Math.round(it.totalBytes / 1_000_000_000.0) } ?: 128L

    val animatedFraction by animateFloatAsState(
        targetValue = info?.usedFraction ?: 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "storageBar"
    )

    var showCustomizeShortcuts by remember { mutableStateOf(false) }
    val activeShortcuts = remember(vm.settings.homeShortcuts, str) {
        val resolved = vm.settings.homeShortcuts
            .mapNotNull { HomeShortcutKey.fromKey(it) }
            .distinct()
            .take(8)
        (resolved.ifEmpty {
            HomeShortcutKey.DEFAULT_KEYS.mapNotNull { HomeShortcutKey.fromKey(it) }
        }).map { shortcutSpecFor(it, str) }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        // Fixed spacings between elements; element heights distribute exact remaining height above nav pill
        val showRecent = vm.settings.showRecentCarousel
        val showPinned = vm.settings.showPinnedBar
        val rowCount = ((activeShortcuts.size + 3) / 4).coerceIn(1, 2)

        val fixedSectionGap = 10.dp
        val topPad = 4.dp
        val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val navPillH = 58.dp * m.scale
        val bottomNavReserve = navBarInset + navPillH + 26.dp

        // Reserve full 4-section proportions so hiding Recent or Pinned Folders leaves empty space instead of stretching Storage or Categories
        val totalSectionGaps = fixedSectionGap * 3

        // Exact fixed overhead inside sections (headers, row gaps, label lines)
        val shortcutsHeaderH = 26.dp
        val shortcutsInnerGap = 10.dp
        val circleToLabelGap = 5.dp
        val labelLineH = 14.dp
        val shortcutsFixedOverhead = shortcutsHeaderH +
            (shortcutsInnerGap * rowCount) +
            ((circleToLabelGap + labelLineH) * rowCount)

        val recentPagerVerticalPad = if (vm.settings.recentCarouselCoverFlow && vm.recentFiles.isNotEmpty()) 6.dp else 0.dp
        val recentFixedOverhead = 20.dp + 8.dp + (recentPagerVerticalPad * 2)

        val usableH = (maxHeight - topPad - bottomNavReserve).coerceAtLeast(300.dp)
        val flexH = (usableH - totalSectionGaps - shortcutsFixedOverhead - recentFixedOverhead).coerceAtLeast(180.dp)

        // Proportional weights summing to 1.0f so Pinned Folders sit cleanly above the nav pill on any screen
        val wStorage = 0.345f
        val wShortcuts = 0.112f * rowCount
        val wRecent = 0.333f
        val wPinned = 0.098f
        val wTotal = (wStorage + wShortcuts + wRecent + wPinned).coerceAtLeast(0.1f)

        val storageH = (flexH * (wStorage / wTotal)).coerceAtLeast(112.dp)
        val circleSize = (flexH * (0.112f / wTotal)).coerceAtLeast(42.dp)
        val recentCardH = (flexH * (wRecent / wTotal)).coerceAtLeast(108.dp)
        val pinPillH = (flexH * (wPinned / wTotal)).coerceAtLeast(36.dp)

        val elemScale = (storageH / 160.dp).coerceIn(0.84f, 1.45f)
        val isSplitScreenCompact = maxHeight < 460.dp
        val compactScrollState = rememberScrollState()
        if (isSplitScreenCompact) {
            BindLiquidBackdropScroll(compactScrollState)
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(fixedSectionGap),
            modifier = Modifier
                .fillMaxSize()
                .then(if (isSplitScreenCompact) Modifier.verticalScroll(compactScrollState) else Modifier)
                .padding(top = topPad, bottom = bottomNavReserve)
        ) {
            // 1. Storage Card (proportional height, compact internal layout matching red box 1)
            val storageInteraction = remember { MutableInteractionSource() }
            GlassCard(
                shape = RoundedCornerShape(22.dp),
                highDetailDispersion = false,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .fillMaxWidth()
                    .height(storageH)
                    .springPress(storageInteraction, 0.96f)
                    .clickable(interactionSource = storageInteraction, indication = null) {
                        vm.openOverlay(OverlayScreen.StorageAnalytics)
                    }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Column {
                            Text(str.internalStorage, fontSize = (12f * elemScale).sp, color = p.muted)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${String.format("%.1f", usedGb)} ${str.gbUsedLabel}",
                                fontSize = (26f * elemScale).sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = (-0.5).sp,
                                color = p.ink
                            )
                            Text(
                                text = str.freeOfGb(String.format("%.1f", freeGb), totalGb),
                                fontSize = (12f * elemScale).sp,
                                color = p.muted
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(end = (44.dp * elemScale) + 12.dp)
                                .height(13.dp * elemScale)
                                .clip(RoundedCornerShape(9.dp))
                                .background(Color(0x36808080))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedFraction)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                p.accent,
                                                Color.hsl((vm.settings.accentHue + 60f) % 360f, 0.92f, 0.62f)
                                            )
                                        )
                                    )
                            )
                            if (vm.isRefreshingStorage) {
                                val shimmerTransition = rememberInfiniteTransition(label = "storageRefreshShimmer")
                                val shimmerFrac by shimmerTransition.animateFloat(
                                    initialValue = -0.35f,
                                    targetValue = 1.35f,
                                    animationSpec = infiniteRepeatable(
                                        animation = tween(durationMillis = 920, easing = LinearEasing),
                                        repeatMode = RepeatMode.Restart
                                    ),
                                    label = "shimmerX"
                                )
                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val bandW = size.width * 0.34f
                                    val startX = shimmerFrac * size.width - bandW * 0.5f
                                    drawRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                Color.Transparent,
                                                Color.White.copy(alpha = 0.45f),
                                                Color.Transparent
                                            ),
                                            startX = startX,
                                            endX = startX + bandW
                                        )
                                    )
                                }
                            }
                        }
                    }

                    val pieBtnSize = 44.dp * elemScale
                    val pieShape = RoundedCornerShape(15.dp)
                    val pieInteraction = remember { MutableInteractionSource() }
                    val showSliceSpinner = vm.isScanningStorageBreakdown || vm.isRefreshingStorage
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(pieBtnSize)
                            .springPress(pieInteraction, 0.84f)
                            .shadow(6.dp, pieShape, ambientColor = p.shadowColor, spotColor = p.shadowColor)
                            .clip(pieShape)
                            .clickable(interactionSource = pieInteraction, indication = null) {
                                vm.openOverlay(OverlayScreen.StorageAnalytics)
                            }
                    ) {
                        FrostedGlassBackdrop(
                            tintTop = p.pillFillTop,
                            tintBottom = p.pillFillBottom,
                            shape = pieShape,
                            highDetailDispersion = false,
                            modifier = Modifier.matchParentSize()
                        )
                        if (showSliceSpinner) {
                            val spinTransition = rememberInfiniteTransition(label = "pieScanArc")
                            val spinAngle by spinTransition.animateFloat(
                                initialValue = 0f,
                                targetValue = 360f,
                                animationSpec = infiniteRepeatable(
                                    animation = tween(durationMillis = 920, easing = LinearEasing),
                                    repeatMode = RepeatMode.Restart
                                ),
                                label = "pieSpinAngle"
                            )
                            Canvas(
                                modifier = Modifier
                                    .matchParentSize()
                                    .padding(3.dp)
                            ) {
                                val strokePx = 2.dp.toPx()
                                drawArc(
                                    color = p.accent.copy(alpha = 0.16f),
                                    startAngle = 0f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    style = Stroke(width = strokePx)
                                )
                                drawArc(
                                    color = p.accent,
                                    startAngle = spinAngle,
                                    sweepAngle = 105f,
                                    useCenter = false,
                                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                                )
                            }
                        }
                        Icon(
                            imageVector = BrokenIcons.PieChart,
                            contentDescription = "Storage analytics",
                            tint = p.accent,
                            modifier = Modifier.size(22.dp * elemScale)
                        )
                        LiquidGlassRimOverlay(
                            shape = pieShape,
                            isDark = p.isDark,
                            strokeWidthDp = 1.25f,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                }
            }

            // 2. Quick Categories Header + Rounded Glass Circle Shortcuts
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 16.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = str.quickCategories,
                        fontSize = (15f * elemScale).sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink
                    )

                    val customInteraction = remember { MutableInteractionSource() }
                    val customBtnSize = 30.dp * elemScale
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(customBtnSize)
                            .springPress(customInteraction, 0.84f)
                            .shadow(6.dp, CircleShape, ambientColor = p.shadowColor, spotColor = p.shadowColor)
                            .clip(CircleShape)
                            .clickable(interactionSource = customInteraction, indication = null) {
                                vm.loadTrash()
                                showCustomizeShortcuts = true
                            }
                    ) {
                        FrostedGlassBackdrop(
                            tintTop = p.pillFillTop,
                            tintBottom = p.pillFillBottom,
                            shape = CircleShape,
                            highDetailDispersion = false,
                            modifier = Modifier.matchParentSize()
                        )
                        Icon(
                            imageVector = BrokenIcons.Tune,
                            contentDescription = str.customizeShortcutsTitle,
                            tint = p.accent,
                            modifier = Modifier.size(15.dp * elemScale)
                        )
                        LiquidGlassRimOverlay(
                            shape = CircleShape,
                            isDark = p.isDark,
                            strokeWidthDp = 1.2f,
                            modifier = Modifier.matchParentSize()
                        )
                    }
                }

                val circleIconSize = circleSize * 0.50f
                activeShortcuts.chunked(4).forEach { rowItems ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        rowItems.forEach { spec ->
                            val tileInteraction = remember { MutableInteractionSource() }
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .springPress(tileInteraction, 0.86f)
                                    .clickable(interactionSource = tileInteraction, indication = null) {
                                        vm.openHomeShortcut(spec.shortcutKey)
                                    }
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(circleSize)
                                        .shadow(8.dp, CircleShape, ambientColor = p.shadowColor, spotColor = p.shadowColor)
                                        .clip(CircleShape)
                                ) {
                                    FrostedGlassBackdrop(
                                        tintTop = p.cardFill,
                                        tintBottom = p.cardFillBottom,
                                        shape = CircleShape,
                                        highDetailDispersion = false,
                                        modifier = Modifier.matchParentSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(spec.color.copy(alpha = if (p.isDark) 0.14f else 0.10f))
                                    )
                                    Icon(
                                        imageVector = spec.icon,
                                        contentDescription = spec.label,
                                        tint = spec.color,
                                        modifier = Modifier.size(circleIconSize)
                                    )
                                    LiquidGlassRimOverlay(
                                        shape = CircleShape,
                                        isDark = p.isDark,
                                        accentGlow = spec.color.copy(alpha = if (p.isDark) 0.55f else 0.42f),
                                        strokeWidthDp = 1.3f,
                                        modifier = Modifier.matchParentSize()
                                    )
                                }
                                Spacer(Modifier.height(5.dp))
                                Text(
                                    text = spec.label,
                                    fontSize = (11.5f * elemScale).sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                        repeat(4 - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }

            // 3. Recent Header + Edge-to-Edge 2-Card Carousel (matching red box 3)
            if (showRecent) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .padding(horizontal = 16.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.Recent)) }
                            .padding(vertical = 1.dp, horizontal = 2.dp)
                    ) {
                        Text(
                            text = str.recentTitle,
                            fontSize = (15f * elemScale).sp,
                            fontWeight = FontWeight.Bold,
                            color = p.ink
                        )
                        Spacer(Modifier.width(4.dp))
                        Icon(
                            imageVector = BrokenIcons.ChevronRight,
                            contentDescription = str.viewAllRecentDesc,
                            tint = p.muted,
                            modifier = Modifier.size(17.dp * elemScale)
                        )
                    }

                    if (vm.recentFiles.isEmpty()) {
                        GlassCard(
                            shape = RoundedCornerShape(22.dp),
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                                .fillMaxWidth()
                                .height(recentCardH)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Text(str.noRecentFilesFound, color = p.muted, fontSize = 13.sp)
                            }
                        }
                    } else if (vm.settings.recentCarouselCoverFlow) {
                        val recentThumbSize = recentCardH * 0.36f
                        val recentIconSize = recentThumbSize * 0.52f
                        val densityState = LocalDensity.current
                        val scope = rememberCoroutineScope()
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val cardWidth = (maxWidth * 0.46f).coerceIn(156.dp, 200.dp)
                            val horizontalPad = ((maxWidth - cardWidth) / 2f).coerceAtLeast(16.dp)
                            val cardWidthPx = with(densityState) { cardWidth.toPx() }
                            val arcDropPx = with(densityState) { 6.dp.toPx() }
                            val totalPages = vm.recentFiles.size + 1
                            val pagerState = rememberPagerState(initialPage = 1, pageCount = { totalPages })

                            HorizontalPager(
                                state = pagerState,
                                pageSize = PageSize.Fixed(cardWidth),
                                pageSpacing = 0.dp,
                                beyondBoundsPageCount = 2,
                                contentPadding = PaddingValues(horizontal = horizontalPad, vertical = recentPagerVerticalPad),
                                key = { idx ->
                                    if (idx == 0) "__recents_entry__"
                                    else vm.recentFiles.getOrNull(idx - 1)?.fullRelativePath ?: idx
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(recentCardH + (recentPagerVerticalPad * 2))
                            ) { page ->
                                val isRecentsEntry = page == 0
                                val item = if (isRecentsEntry) null else vm.recentFiles.getOrNull(page - 1) ?: return@HorizontalPager
                                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction)
                                    .coerceIn(-2.2f, 2.2f)
                                val absOffset = kotlin.math.abs(pageOffset)
                                val focus = (1f - absOffset).coerceIn(0f, 1f)
                                val cardScale = 1f - (absOffset.coerceAtMost(1.6f) * 0.14f)
                                val cardAlpha = (1f - absOffset * 0.28f).coerceIn(0.42f, 1f)
                                val cardZ = if (absOffset < 0.5f) 2f - absOffset else 1f - (absOffset * 0.2f)
                                val isCentered = absOffset < 0.35f
                                val rimAlpha = ((focus - 0.20f) / 0.80f).coerceIn(0f, 1f)
                                val cardShape = RoundedCornerShape(22.dp)
                                val cardKey = item?.fullRelativePath ?: "__recents_entry__"
                                val cardInteraction = remember(cardKey) { MutableInteractionSource() }

                                GlassCard(
                                    shape = cardShape,
                                    selected = false,
                                    highDetailDispersion = false,
                                    hasShadow = false,
                                    modifier = Modifier
                                        .zIndex(cardZ)
                                        .graphicsLayer {
                                            scaleX = cardScale
                                            scaleY = cardScale
                                            alpha = cardAlpha
                                            translationX = pageOffset * (cardWidthPx * 0.26f)
                                            translationY = absOffset * arcDropPx
                                            rotationZ = -pageOffset * 5f
                                            rotationY = pageOffset * 13f
                                            cameraDistance = 12f * densityState.density
                                        }
                                        .width(cardWidth)
                                        .height(recentCardH)
                                        .springPress(cardInteraction, 0.93f)
                                        .then(
                                            if (rimAlpha > 0.02f) {
                                                Modifier.border(
                                                    width = (1.5f * rimAlpha).dp,
                                                    brush = Brush.linearGradient(
                                                        listOf(
                                                            Color.White.copy(alpha = 0.82f * rimAlpha),
                                                            p.accent.copy(alpha = 0.48f * rimAlpha),
                                                            Color.White.copy(alpha = 0.28f * rimAlpha)
                                                        )
                                                    ),
                                                    shape = cardShape
                                                )
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .combinedClickable(
                                            interactionSource = cardInteraction,
                                            indication = null,
                                            onClick = {
                                                if (isRecentsEntry) {
                                                    vm.openOverlay(OverlayScreen.CategoryList(FileCategory.Recent))
                                                } else if (isCentered) {
                                                    item?.let { vm.openOrToggle(it, vm.recentFiles) }
                                                } else {
                                                    scope.launch { pagerState.animateScrollToPage(page) }
                                                }
                                            },
                                            onLongClick = {
                                                if (!isRecentsEntry) {
                                                    item?.let { vm.actionTarget = it }
                                                }
                                            }
                                        )
                                ) {
                                    if (isRecentsEntry) {
                                        Column(
                                            verticalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(13.dp)
                                        ) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(recentThumbSize)
                                                    .clip(RoundedCornerShape(15.dp))
                                                    .background(Color(0xFF38BDF8).copy(alpha = if (p.isDark) 0.22f else 0.16f))
                                                    .border(
                                                        width = 1.dp,
                                                        color = Color(0xFF38BDF8).copy(alpha = 0.42f),
                                                        shape = RoundedCornerShape(15.dp)
                                                    )
                                            ) {
                                                Icon(
                                                    imageVector = BrokenIcons.History,
                                                    contentDescription = str.recentsCardLabel,
                                                    tint = Color(0xFF38BDF8),
                                                    modifier = Modifier.size(recentIconSize)
                                                )
                                            }
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Text(
                                                    text = str.recentsCardLabel,
                                                    fontSize = (14.5f * elemScale).sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = p.ink,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Icon(
                                                    imageVector = BrokenIcons.ChevronRight,
                                                    contentDescription = null,
                                                    tint = p.accent,
                                                    modifier = Modifier.size(16.dp * elemScale)
                                                )
                                            }
                                        }
                                    } else if (item != null) {
                                        RecentFileCardContent(
                                            item = item,
                                            vm = vm,
                                            thumbSize = recentThumbSize,
                                            iconSize = recentIconSize,
                                            elemScale = elemScale
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val recentThumbSize = recentCardH * 0.36f
                        val recentIconSize = recentThumbSize * 0.52f
                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val cardWidth = (maxWidth - 32.dp - 12.dp) / 2f
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(vm.recentFiles, key = { it.fullRelativePath }) { item ->
                                    val cardInteraction = remember { MutableInteractionSource() }
                                    GlassCard(
                                        shape = RoundedCornerShape(22.dp),
                                        selected = false,
                                        highDetailDispersion = false,
                                        hasShadow = false,
                                        modifier = Modifier
                                            .width(cardWidth)
                                            .height(recentCardH)
                                            .springPress(cardInteraction, 0.93f)
                                            .combinedClickable(
                                                interactionSource = cardInteraction,
                                                indication = null,
                                                onClick = { vm.openOrToggle(item, vm.recentFiles) },
                                                onLongClick = { vm.actionTarget = item }
                                            )
                                    ) {
                                        RecentFileCardContent(
                                            item = item,
                                            vm = vm,
                                            thumbSize = recentThumbSize,
                                            iconSize = recentIconSize,
                                            elemScale = elemScale
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Pinned Folders Pill Bar + "+ Pin" button (cleanly above floating nav pill)
            if (showPinned) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    items(vm.settings.pinnedFolders, key = { it.joinToString("/") }) { segs ->
                        val label = segs.lastOrNull() ?: str.internalShort
                        val pinInteraction = remember { MutableInteractionSource() }
                        GlassCard(
                            shape = RoundedCornerShape(16.dp),
                            highDetailDispersion = false,
                            hasShadow = false,
                            modifier = Modifier
                                .height(pinPillH)
                                .springPress(pinInteraction, 0.88f)
                                .combinedClickable(
                                    interactionSource = pinInteraction,
                                    indication = null,
                                    onClick = { vm.openPinnedFolder(segs) },
                                    onLongClick = { vm.togglePinFolder(segs) }
                                )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(horizontal = 13.dp)
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.Folder,
                                    contentDescription = label,
                                    tint = p.accent,
                                    modifier = Modifier.size(17.dp * elemScale)
                                )
                                Text(
                                    text = label,
                                    fontSize = (12.5f * elemScale).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.ink,
                                    maxLines = 1
                                )
                            }
                        }
                    }

                    item(key = "__add_pin__") {
                        val addPinInteraction = remember { MutableInteractionSource() }
                        GlassCard(
                            shape = RoundedCornerShape(16.dp),
                            highDetailDispersion = false,
                            hasShadow = false,
                            modifier = Modifier
                                .height(pinPillH)
                                .springPress(addPinInteraction, 0.88f)
                                .clickable(
                                    interactionSource = addPinInteraction,
                                    indication = null,
                                    onClick = { vm.openPinPicker() }
                                )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(horizontal = 13.dp)
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.Add,
                                    contentDescription = str.pinFolderDesc,
                                    tint = p.accent,
                                    modifier = Modifier.size(17.dp * elemScale)
                                )
                                Text(
                                    text = str.pinBtn,
                                    fontSize = (12.5f * elemScale).sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.accent,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showCustomizeShortcuts) {
            CustomizeShortcutsSheet(
                vm = vm,
                onDismiss = { showCustomizeShortcuts = false }
            )
        }
    }
}

@Composable
private fun CustomizeShortcutsSheet(
    vm: GlimpseViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    val selectedKeys = vm.settings.homeShortcuts

    val orderedOptions = remember(selectedKeys) {
        val active = selectedKeys.mapNotNull { HomeShortcutKey.fromKey(it) }
        val inactive = HomeShortcutKey.entries.filterNot { it.key in selectedKeys }
        active + inactive
    }

    FrostedGlassBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = str.customizeShortcutsTitle,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.accentSoft)
                            .border(1.dp, p.accent, CircleShape)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "${selectedKeys.size} / 8",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.accent,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    TextButton(
                        onClick = { vm.resetHomeShortcuts() },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = str.reset,
                            fontSize = 13.sp,
                            color = p.muted,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.accentSoft)
                            .clickable(onClick = onDismiss)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = str.done,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.accent,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Text(
                text = str.customizeShortcutsReorderDesc,
                fontSize = 12.sp,
                color = p.muted
            )

            val listHeight = (m.screenHeightDp * 0.50f).dp
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 24.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(listHeight)
            ) {
                items(orderedOptions, key = { it.key }) { itemKey ->
                    val spec = shortcutSpecFor(itemKey, str)
                    val activeIndex = selectedKeys.indexOf(itemKey.key)
                    val isSelected = activeIndex >= 0

                    val subtitle: String? = when (itemKey) {
                        HomeShortcutKey.LargeFiles -> str.filesOver(formatLargeFileThreshold(vm.settings.largeFileMinMb))
                        HomeShortcutKey.RecycleBin -> str.itemsInBin(vm.trashItems.size)
                        HomeShortcutKey.FtpServer -> if (vm.ftpRunning) str.ftpRunningDesc else null
                        HomeShortcutKey.WebShare -> if (vm.webShareRunning) str.webShareRunningDesc else null
                        else -> null
                    }

                    GlassCard(
                        shape = RoundedCornerShape(18.dp),
                        selected = isSelected,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.toggleHomeShortcut(itemKey.key) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(40.dp * m.scale)
                                    .clip(CircleShape)
                                    .background(spec.color.copy(alpha = if (p.isDark) 0.20f else 0.14f))
                                    .border(1.dp, spec.color.copy(alpha = 0.45f), CircleShape)
                            ) {
                                Icon(
                                    imageVector = spec.icon,
                                    contentDescription = spec.label,
                                    tint = spec.color,
                                    modifier = Modifier.size(20.dp * m.scale)
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = spec.label,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (subtitle != null) {
                                    Text(
                                        text = subtitle,
                                        fontSize = 11.sp,
                                        color = p.muted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            if (isSelected) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { vm.moveHomeShortcut(itemKey.key, -1) },
                                        enabled = activeIndex > 0,
                                        modifier = Modifier.size(30.dp * m.scale)
                                    ) {
                                        Icon(
                                            imageVector = BrokenIcons.KeyboardArrowUp,
                                            contentDescription = "Move up",
                                            tint = if (activeIndex > 0) p.ink else p.muted.copy(alpha = 0.35f),
                                            modifier = Modifier.size(19.dp * m.scale)
                                        )
                                    }
                                    IconButton(
                                        onClick = { vm.moveHomeShortcut(itemKey.key, 1) },
                                        enabled = activeIndex < selectedKeys.lastIndex,
                                        modifier = Modifier.size(30.dp * m.scale)
                                    ) {
                                        Icon(
                                            imageVector = BrokenIcons.KeyboardArrowDown,
                                            contentDescription = "Move down",
                                            tint = if (activeIndex < selectedKeys.lastIndex) p.ink else p.muted.copy(alpha = 0.35f),
                                            modifier = Modifier.size(19.dp * m.scale)
                                        )
                                    }
                                }
                            }

                            Switch(
                                checked = isSelected,
                                onCheckedChange = { vm.toggleHomeShortcut(itemKey.key) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BrowseTabContent(
    vm: GlimpseViewModel,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val isSelecting = vm.selectedKeys.isNotEmpty() && vm.overlays.isEmpty()
    var showStoragePicker by remember { mutableStateOf(false) }
    val externalStorages = remember(showStoragePicker, vm.currentPath) {
        vm.repo.listRemovableStorages()
    }
    val activeExternal = externalStorages.firstOrNull { (_, segs) ->
        vm.currentPath.size >= segs.size && vm.currentPath.take(segs.size) == segs
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        // Breadcrumb or Selection Header Bar
        GlassCard(
            shape = RoundedCornerShape(20.dp),
            hasShadow = false,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (isSelecting) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                ) {
                    GlassCircleButton(
                        icon = BrokenIcons.Close,
                        contentDescription = str.cancelSelectionDesc,
                        size = 36.dp,
                        onClick = { vm.clearSelection() }
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = str.selectedCount(vm.selectedKeys.size),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink
                    )
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { vm.selectAll(vm.browseItems) }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(str.selectAll, fontWeight = FontWeight.SemiBold, color = p.accent)
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp)
                ) {
                    val inRootFs = vm.isBrowsingRoot && activeExternal == null
                    val baseLabel = when {
                        activeExternal != null -> activeExternal.first
                        inRootFs -> str.rootFsLabel
                        else -> str.internalShort
                    }
                    val baseSegments = when {
                        activeExternal != null -> activeExternal.second
                        inRootFs -> listOf(ROOT_PATH_SENTINEL)
                        else -> emptyList()
                    }
                    val displaySegments = vm.currentPath.drop(baseSegments.size)
                    LazyRow(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        item {
                            val isBase = displaySegments.isEmpty()
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isBase) p.accent.copy(alpha = 0.24f) else Color.Transparent)
                                    .clickable { showStoragePicker = true }
                                    .padding(horizontal = 11.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = baseLabel,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (inRootFs) p.accent else p.ink
                                )
                            }
                        }
                        items(displaySegments.size) { index ->
                            val seg = displaySegments[index]
                            val isLast = index == displaySegments.lastIndex
                            val targetPath = baseSegments + displaySegments.take(index + 1)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = BrokenIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = p.muted,
                                    modifier = Modifier.size(18.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (isLast) p.accent.copy(alpha = 0.24f) else Color.Transparent)
                                        .clickable { vm.loadBrowse(targetPath) }
                                        .padding(horizontal = 11.dp, vertical = 8.dp)
                                ) {
                                    Text(seg, fontWeight = FontWeight.SemiBold, color = p.ink)
                                }
                            }
                        }
                    }

                    if (vm.clipboard != null) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { vm.pasteClipboard() }
                                .padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(str.pasteHere, fontWeight = FontWeight.SemiBold, color = p.accent)
                        }
                    }

                    UnifiedViewSortButton(
                        currentSort = vm.settings.sortMode,
                        isGridView = vm.settings.isGridView,
                        onSelectSort = { vm.setBrowseSort(it) },
                        onToggleView = { vm.toggleViewMode() },
                        showViewToggle = true,
                        wrapInGlass = false
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (vm.isBrowseLoading && vm.browseItems.isEmpty()) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(str.loading, color = p.muted)
            }
        } else if (vm.browseItems.isEmpty()) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(str.nothingHereYet, color = p.muted)
            }
        } else if (vm.settings.isGridView) {
            val browseScrollKey = "browse:${vm.currentPath.joinToString("/")}"
            val gridState = vm.gridStateFor(browseScrollKey)
            BindLiquidBackdropScroll(gridState)
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(vm.settings.gridColumns),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 96.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(vm.browseItems, key = { it.fullRelativePath }) { item ->
                    val selected = isSelecting && vm.selectedKeys.containsKey(item.fullRelativePath)
                    FileGridItemCard(
                        item = item,
                        vm = vm,
                        isSelecting = isSelecting,
                        isSelected = selected,
                        onClick = { vm.openOrToggle(item, vm.browseItems) },
                        onLongClick = { vm.toggleSelection(item) },
                        onMoreClick = { vm.actionTarget = item }
                    )
                }
            }
        } else {
            val browseScrollKey = "browse:${vm.currentPath.joinToString("/")}"
            val listState = vm.listStateFor(browseScrollKey)
            BindLiquidBackdropScroll(listState)
            LazyColumn(
                state = listState,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 96.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(vm.browseItems, key = { it.fullRelativePath }) { item ->
                    val selected = isSelecting && vm.selectedKeys.containsKey(item.fullRelativePath)
                    FileListItemRow(
                        item = item,
                        vm = vm,
                        isSelecting = isSelecting,
                        isSelected = selected,
                        onClick = { vm.openOrToggle(item, vm.browseItems) },
                        onLongClick = { vm.toggleSelection(item) },
                        onMoreClick = { vm.actionTarget = item }
                    )
                }
            }
        }
    }

    if (showStoragePicker) {
        val inRootFs = vm.isBrowsingRoot && activeExternal == null
        FrostedGlassBottomSheet(onDismissRequest = { showStoragePicker = false }) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
            ) {
                Text(
                    text = str.chooseStorageTitle,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.ink,
                    modifier = Modifier.padding(bottom = 4.dp)
                )

                val storageOptions = buildList<Triple<String, List<String>, Boolean>> {
                    add(Triple(str.internalStorage, emptyList(), !inRootFs && activeExternal == null))
                    if (vm.settings.rootModeEnabled) {
                        add(Triple(str.rootFsLabel, listOf(ROOT_PATH_SENTINEL), inRootFs))
                    }
                    externalStorages.forEach { (label, segs) ->
                        add(Triple(label, segs, activeExternal?.second == segs))
                    }
                }

                storageOptions.forEach { (label, targetSegs, selected) ->
                    val optInteraction = remember(label, targetSegs) { MutableInteractionSource() }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .springPress(optInteraction, 0.96f)
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) p.accent.copy(alpha = 0.20f) else Color(0x18808080))
                            .border(
                                width = 1.dp,
                                color = if (selected) p.accent.copy(alpha = 0.55f) else p.cardBorder.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable(interactionSource = optInteraction, indication = null) {
                                showStoragePicker = false
                                vm.loadBrowse(targetSegs)
                            }
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Icon(
                            imageVector = BrokenIcons.Storage,
                            contentDescription = null,
                            tint = if (selected) p.accent else p.ink,
                            modifier = Modifier.size(21.dp)
                        )
                        Text(
                            text = label,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (selected) p.accent else p.ink,
                            modifier = Modifier.weight(1f)
                        )
                        if (selected) {
                            Icon(
                                imageVector = BrokenIcons.Check,
                                contentDescription = null,
                                tint = p.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
fun FloatingLiquidNavPill(
    activeTab: Int,
    isSelecting: Boolean,
    compactNav: Boolean = false,
    onSelectTab: (Int) -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onZip: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    val basePillW = if (isSelecting) 340.dp else if (compactNav) 184.dp else 224.dp
    val pillWidth by animateDpAsState(
        targetValue = basePillW * m.wScale,
        animationSpec = spring(
            dampingRatio = 0.46f,
            stiffness = 520f
        ),
        label = "navWidth"
    )

    Box(
        modifier = modifier
            .width(pillWidth)
            .height(58.dp * m.scale)
            .shadow(14.dp, CircleShape, ambientColor = p.shadowColor, spotColor = p.shadowColor)
            .clip(CircleShape)
    ) {
        FrostedGlassBackdrop(
            tintTop = p.pillFillTop,
            tintBottom = p.pillFillBottom,
            shape = CircleShape,
            useSceneBackdrop = true,
            highDetailDispersion = false,
            modifier = Modifier.matchParentSize()
        )
        Box(modifier = Modifier.fillMaxSize().padding(6.dp)) {
        if (isSelecting) {
            Row(
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxSize()
            ) {
                NavActionBtn(BrokenIcons.ContentCopy, str.copy, p.ink, onCopy, Modifier.weight(1f))
                NavActionBtn(BrokenIcons.DriveFileMove, str.move, p.ink, onMove, Modifier.weight(1f))
                NavActionBtn(BrokenIcons.Archive, str.zip, p.ink, onZip, Modifier.weight(1f))
                NavActionBtn(BrokenIcons.Share, str.share, p.ink, onShare, Modifier.weight(1f))
                NavActionBtn(BrokenIcons.Delete, str.delete, Color(0xFFE5484D), onDelete, Modifier.weight(1f))
            }
        } else {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val halfWidth = maxWidth / 2f
                val indicatorOffset by animateDpAsState(
                    targetValue = if (activeTab == 0) 0.dp else halfWidth,
                    animationSpec = spring(
                        dampingRatio = 0.44f,
                        stiffness = 520f
                    ),
                    label = "navIndicator"
                )
                Box(
                    modifier = Modifier
                        .offset(x = indicatorOffset)
                        .width(halfWidth)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = if (p.isDark) 0.24f else 0.72f),
                                    p.accent.copy(alpha = if (p.isDark) 0.34f else 0.26f)
                                )
                            )
                        )
                ) {
                    LiquidGlassRimOverlay(
                        shape = CircleShape,
                        isDark = p.isDark,
                        strokeWidthDp = 1.2f,
                        modifier = Modifier.matchParentSize()
                    )
                }

                Row(modifier = Modifier.fillMaxSize()) {
                    NavTabBtn(
                        icon = BrokenIcons.Home,
                        label = str.tabHome,
                        ink = p.ink,
                        onClick = { onSelectTab(0) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    NavTabBtn(
                        icon = BrokenIcons.Folder,
                        label = str.tabBrowse,
                        ink = p.ink,
                        onClick = { onSelectTab(1) },
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
        }
        }
        LiquidGlassRimOverlay(
            shape = CircleShape,
            isDark = p.isDark,
            strokeWidthDp = 1.45f,
            modifier = Modifier.matchParentSize()
        )
    }
}

@Composable
private fun NavTabBtn(
    icon: ImageVector,
    label: String,
    ink: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .springPress(interaction, 0.87f)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = ink, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(text = label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = ink)
    }
}

@Composable
private fun NavActionBtn(
    icon: ImageVector,
    label: String,
    ink: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .fillMaxHeight()
            .springPress(interaction, 0.85f)
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = ink, modifier = Modifier.size(20.dp))
        Text(text = label, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = ink, textAlign = TextAlign.Center)
    }
}

@Composable
private fun RecentFileCardContent(
    item: FileItem,
    vm: GlimpseViewModel,
    thumbSize: Dp,
    iconSize: Dp,
    elemScale: Float
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxSize()
            .padding(13.dp)
    ) {
        FileThumbnailBadge(
            item = item,
            vm = vm,
            modifier = Modifier.size(thumbSize),
            cornerRadius = 15.dp,
            iconSize = iconSize
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = item.displayName(p.showFileExtensions),
                fontSize = (13.5f * elemScale).sp,
                fontWeight = FontWeight.SemiBold,
                color = p.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${str.relativeTime(item.modifiedMs)} · ${formatBytes(item.size)}",
                fontSize = (11.5f * elemScale).sp,
                color = p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
