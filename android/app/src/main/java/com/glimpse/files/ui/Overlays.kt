package com.glimpse.files.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Slider
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import com.glimpse.files.data.AppFont
import com.glimpse.files.data.AppUpdateManager
import com.glimpse.files.data.CornerStyle
import com.glimpse.files.data.FileCategory
import com.glimpse.files.data.FileItem
import com.glimpse.files.data.RomanizeMode
import com.glimpse.files.data.ShizukuConnectionState
import com.glimpse.files.data.ThemeMode
import com.glimpse.files.data.WallpaperStyle
import com.glimpse.files.data.formatLargeFileThreshold
import kotlin.math.roundToInt
import kotlin.math.atan2
import kotlin.math.hypot

@Composable
fun OverlayShell(
    title: String,
    vm: GlimpseViewModel,
    isSelecting: Boolean = false,
    onSelectAll: (() -> Unit)? = null,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    val p = LocalGlimpsePalette.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(p.bg1)
    ) {
        LiquidWallpaper()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            if (isSelecting) {
                GlassCircleButton(
                    icon = BrokenIcons.Close,
                    contentDescription = "Cancel selection",
                    size = 40.dp,
                    onClick = { vm.clearSelection() }
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "${vm.selectedKeys.size} selected",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.ink
                )
                Spacer(Modifier.weight(1f))
                if (onSelectAll != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onSelectAll)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text("Select all", fontWeight = FontWeight.SemiBold, color = p.accent)
                    }
                }
            } else {
                GlassCircleButton(
                    icon = BrokenIcons.ArrowBack,
                    contentDescription = "Back",
                    size = 40.dp,
                    onClick = onBack
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            content()
        }
        }
    }
}

@Composable
fun CategoryOverlayScreen(
    category: FileCategory,
    vm: GlimpseViewModel
) {
    val p = LocalGlimpsePalette.current
    val isSelecting = vm.selectedKeys.isNotEmpty()
    val itemsList = vm.itemsForCategory(category)
    val currentSort = vm.sortForCategory(category)
    val isLoading = vm.isCategoryLoading(category)

    OverlayShell(
        title = category.label,
        vm = vm,
        isSelecting = isSelecting,
        onSelectAll = { vm.selectAll(itemsList) },
        onBack = { vm.popOverlay() }
    ) {
        val isImagesCategory = category == FileCategory.Images
        Column(modifier = Modifier.fillMaxSize()) {
            FilterAndViewBar(
                currentSort = currentSort,
                isGridView = if (isImagesCategory) true else vm.settings.isGridView,
                onSelectSort = { vm.changeCategorySort(category, it) },
                onToggleView = { vm.toggleViewMode() },
                showViewToggle = !isImagesCategory
            )
            Spacer(Modifier.height(10.dp))

            if (isLoading && itemsList.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text("Loading...", color = p.muted)
                }
            } else if (itemsList.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text("Nothing here yet.", color = p.muted)
                }
            } else if (isImagesCategory || vm.settings.isGridView) {
                val catScrollKey = "cat:${category.key}"
                val catGridState = vm.gridStateFor(catScrollKey)
                BindLiquidBackdropScroll(catGridState)
                LazyVerticalGrid(
                    state = catGridState,
                    columns = GridCells.Fixed(if (isImagesCategory) 3 else vm.settings.gridColumns),
                    verticalArrangement = Arrangement.spacedBy(if (isImagesCategory) 8.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (isImagesCategory) 8.dp else 12.dp),
                    contentPadding = PaddingValues(bottom = if (isSelecting) 96.dp else 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(itemsList, key = { it.fullRelativePath }) { item ->
                        val selected = isSelecting && vm.selectedKeys.containsKey(item.fullRelativePath)
                        if (isImagesCategory) {
                            ImageGallerySquareTile(
                                item = item,
                                vm = vm,
                                isSelecting = isSelecting,
                                isSelected = selected,
                                onClick = { vm.openOrToggle(item, itemsList) },
                                onLongClick = { vm.toggleSelection(item) },
                                onMoreClick = { vm.actionTarget = item }
                            )
                        } else {
                            FileGridItemCard(
                                item = item,
                                vm = vm,
                                isSelecting = isSelecting,
                                isSelected = selected,
                                onClick = { vm.openOrToggle(item, itemsList) },
                                onLongClick = { vm.toggleSelection(item) },
                                onMoreClick = { vm.actionTarget = item }
                            )
                        }
                    }
                }
            } else {
                val catScrollKey = "cat:${category.key}"
                val catListState = vm.listStateFor(catScrollKey)
                BindLiquidBackdropScroll(catListState)
                LazyColumn(
                    state = catListState,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = if (isSelecting) 96.dp else 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(itemsList, key = { it.fullRelativePath }) { item ->
                        val selected = isSelecting && vm.selectedKeys.containsKey(item.fullRelativePath)
                        FileListItemRow(
                            item = item,
                            vm = vm,
                            isSelecting = isSelecting,
                            isSelected = selected,
                            onClick = { vm.openOrToggle(item, itemsList) },
                            onLongClick = { vm.toggleSelection(item) },
                            onMoreClick = { vm.actionTarget = item }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try { focusRequester.requestFocus() } catch (_: Exception) {}
    }

    val matchingCategories = remember(vm.searchQuery) {
        val q = vm.searchQuery.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else FileCategory.entries.filter {
            it != FileCategory.Recent && it.label.lowercase().contains(q)
        }
    }

    OverlayShell(
        title = "Search",
        vm = vm,
        onBack = { vm.popOverlay() }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            GlassCard(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                ) {
                    Icon(BrokenIcons.Search, contentDescription = null, tint = p.muted)
                    Spacer(Modifier.width(8.dp))
                    OutlinedTextField(
                        value = vm.searchQuery,
                        onValueChange = { vm.onSearchQueryChange(it) },
                        placeholder = { Text("Search files, folders, categories", color = p.muted) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester)
                    )
                    if (vm.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { vm.onSearchQueryChange("") }) {
                            Icon(BrokenIcons.Close, contentDescription = "Clear", tint = p.muted)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (vm.searchQuery.trim().isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text(
                        "Type to search every file, folder and category.",
                        color = p.muted,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val searchListState = vm.listStateFor("search")
                BindLiquidBackdropScroll(searchListState)
                LazyColumn(
                    state = searchListState,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (matchingCategories.isNotEmpty()) {
                        item {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                matchingCategories.forEach { cat ->
                                    val c = categoryColor(cat)
                                    GlassCard(
                                        shape = RoundedCornerShape(18.dp),
                                        modifier = Modifier.clickable { vm.openOverlay(OverlayScreen.CategoryList(cat)) }
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(10.dp)
                                                    .clip(CircleShape)
                                                    .background(c)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(cat.label, fontWeight = FontWeight.SemiBold, color = p.ink)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (vm.searchResults.isEmpty() && matchingCategories.isEmpty()) {
                        item {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxWidth().padding(top = 48.dp)
                            ) {
                                Text("No matches. Try a shorter name.", color = p.muted)
                            }
                        }
                    } else {
                        items(vm.searchResults, key = { it.fullRelativePath }) { item ->
                            FileListItemRow(
                                item = item,
                                vm = vm,
                                isSelecting = false,
                                isSelected = false,
                                onClick = {
                                    if (item.isDir) vm.navigateToFolder(item)
                                    else vm.openOrToggle(item, vm.searchResults)
                                },
                                onLongClick = { vm.actionTarget = item },
                                onMoreClick = { vm.actionTarget = item }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun StorageAnalyticsOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    val info = vm.storageInfo
    val slices = remember(info) {
        info?.slices?.filter { it.bytes > 0L } ?: emptyList()
    }
    var selectedIndex by remember { mutableIntStateOf(-1) }
    val totalBytes = slices.sumOf { it.bytes }.coerceAtLeast(1L)

    val sweepProgress by animateFloatAsState(
        targetValue = 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessVeryLow),
        label = "donutSweep"
    )

    OverlayShell(
        title = "Storage analytics",
        vm = vm,
        onBack = { vm.popOverlay() }
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 24.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(vertical = 10.dp)
                    .size(240.dp * LocalGlimpseMetrics.current.scale)
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(slices) {
                            detectTapGestures { offset ->
                                val cx = size.width / 2f
                                val cy = size.height / 2f
                                val dx = offset.x - cx
                                val dy = offset.y - cy
                                val dist = hypot(dx, dy)
                                val outerR = minOf(size.width, size.height) / 2f
                                val innerR = outerR * 0.45f
                                if (dist in innerR..outerR && slices.isNotEmpty()) {
                                    var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                                    if (angle < 0f) angle += 360f
                                    var acc = 0f
                                    for (i in slices.indices) {
                                        val sweep = slices[i].bytes.toFloat() / totalBytes.toFloat() * 360f
                                        if (angle in acc..(acc + sweep)) {
                                            selectedIndex = if (selectedIndex == i) -1 else i
                                            break
                                        }
                                        acc += sweep
                                    }
                                }
                            }
                        }
                ) {
                    var startAngle = -90f
                    slices.forEachIndexed { i, slice ->
                        val sweep = (slice.bytes.toFloat() / totalBytes.toFloat()) * 360f * sweepProgress
                        val isPicked = selectedIndex == i
                        val strokeWidth = if (isPicked) 38.dp.toPx() else 28.dp.toPx()
                        val alpha = if (selectedIndex < 0 || isPicked) 1f else 0.48f
                        val pad = strokeWidth / 2f + 6.dp.toPx()
                        drawArc(
                            color = Color(slice.colorHex).copy(alpha = alpha),
                            startAngle = startAngle,
                            sweepAngle = (sweep - 2.2f).coerceAtLeast(1f),
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = Size(size.width - pad * 2f, size.height - pad * 2f),
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Butt)
                        )
                        startAngle += sweep
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val activeSlice = slices.getOrNull(selectedIndex)
                    val displayGb = (activeSlice?.bytes ?: totalBytes) / 1_000_000_000.0
                    Text(
                        text = String.format("%.1f", displayGb),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = p.ink
                    )
                    Text(
                        text = if (activeSlice != null) "GB, ${activeSlice.name}" else "GB used",
                        fontSize = 13.sp,
                        color = p.muted
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            slices.forEachIndexed { i, slice ->
                val isPicked = selectedIndex == i
                val c = Color(slice.colorHex)
                GlassCard(
                    shape = RoundedCornerShape(18.dp),
                    selected = isPicked,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .clickable { selectedIndex = if (selectedIndex == i) -1 else i }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(c)
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = slice.name,
                            fontWeight = FontWeight.Bold,
                            color = p.ink,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = String.format("%.1f GB", slice.bytes / 1_000_000_000.0),
                            color = p.ink
                        )
                    }
                }
            }
        }
    }
}

private data class ToolTileSpec(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val color: Color,
    val onClick: () -> Unit
)

@Composable
fun MoreToolsOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    val binCount = vm.trashItems.size
    val tools = listOf(
        ToolTileSpec(
            "Recycle Bin",
            "$binCount item${if (binCount == 1) "" else "s"}",
            BrokenIcons.Delete,
            Color(0xFFE8590C)
        ) { vm.openOverlay(OverlayScreen.RecycleBin) },
        ToolTileSpec(
            "FTP server",
            if (vm.ftpRunning) "Running" else "Stopped",
            BrokenIcons.Wifi,
            Color(0xFF17B88A)
        ) { vm.openOverlay(OverlayScreen.FtpServer) },
        ToolTileSpec(
            "Archives",
            "Inspect and extract",
            BrokenIcons.Archive,
            Color(0xFFE8960F)
        ) { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.Archives)) },
        ToolTileSpec(
            "Compress",
            "Create .zip archive",
            BrokenIcons.Folder,
            Color(0xFF7B61FF)
        ) { vm.zipDialogTarget = vm.currentPath to emptyList() },
        ToolTileSpec(
            "Large files",
            "Over ${formatLargeFileThreshold(vm.settings.largeFileMinMb)}",
            BrokenIcons.Storage,
            Color(0xFFF0457F)
        ) { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.LargeFiles)) },
        ToolTileSpec(
            "This week",
            "Changed in 7 days",
            BrokenIcons.Schedule,
            Color(0xFF2A8CF0)
        ) { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.ThisWeek)) }
    )

    OverlayShell(title = "More", vm = vm, onBack = { vm.popOverlay() }) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(vm.settings.gridColumns),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(tools) { tool ->
                val interaction = remember { MutableInteractionSource() }
                GlassCard(
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .springPress(interaction, 0.95f)
                        .clickable(interactionSource = interaction, indication = null, onClick = tool.onClick)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Icon(tool.icon, contentDescription = null, tint = tool.color, modifier = Modifier.size(30.dp))
                        Text(tool.title, fontWeight = FontWeight.Bold, color = p.ink)
                        Text(tool.subtitle, fontSize = 12.sp, color = p.muted)
                    }
                }
            }
        }
    }
}

@Composable
fun RecycleBinOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    OverlayShell(title = "Recycle Bin", vm = vm, onBack = { vm.popOverlay() }) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "Items are removed for good after ${vm.settings.binRetentionDays} days.",
                fontSize = 13.sp,
                color = p.muted
            )
            Spacer(Modifier.height(12.dp))

            if (vm.isTrashEmptying) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text("Emptying Recycle Bin...", color = p.muted)
                }
            } else if (vm.trashItems.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text(
                        "The Recycle Bin is empty. Deleted files wait here until you restore or wipe them.",
                        color = p.muted,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val binListState = rememberLazyListState()
                BindLiquidBackdropScroll(binListState)
                LazyColumn(
                    state = binListState,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(vm.trashItems, key = { it.id }) { item ->
                        GlassCard(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(p.accent.copy(alpha = 0.20f))
                                ) {
                                    Icon(
                                        imageVector = if (item.isDir) BrokenIcons.Folder else BrokenIcons.Delete,
                                        contentDescription = null,
                                        tint = p.accent
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.name,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${formatBytes(item.size)}, deleted ${formatRelativeTime(item.deletedAtMs)}",
                                        fontSize = 12.sp,
                                        color = p.muted
                                    )
                                }
                                GlassCircleButton(
                                    icon = BrokenIcons.Restore,
                                    contentDescription = "Restore",
                                    size = 38.dp,
                                    onClick = { vm.restoreTrashItem(item) }
                                )
                                GlassCircleButton(
                                    icon = BrokenIcons.Close,
                                    contentDescription = "Delete forever",
                                    size = 38.dp,
                                    tint = Color(0xFFE5484D),
                                    onClick = { vm.wipeTrashItem(item) }
                                )
                            }
                        }
                    }

                    item {
                        Spacer(Modifier.height(6.dp))
                        GlassCard(
                            shape = RoundedCornerShape(18.dp),
                            selected = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { vm.emptyTrash() }
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp)
                            ) {
                                Text("Empty Recycle Bin", fontWeight = FontWeight.Bold, color = p.ink)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FtpServerOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    OverlayShell(title = "FTP server", vm = vm, onBack = { vm.popOverlay() }) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
            GlassCard(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Wireless transfer", fontWeight = FontWeight.Bold, color = p.ink)
                        Text(
                            text = if (vm.ftpRunning) "Server is running" else "Server is stopped",
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    }
                    Switch(
                        checked = vm.ftpRunning,
                        onCheckedChange = { vm.toggleFtpServer(it) }
                    )
                }
            }

            if (vm.ftpRunning) {
                val url = "ftp://${vm.ftpIp}:${vm.settings.ftpPort}"
                GlassCard(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth().padding(20.dp)
                    ) {
                        Text(url, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = p.ink)
                        Text(
                            "User ${vm.settings.ftpUser}, password ${vm.settings.ftpPass}",
                            fontSize = 13.sp,
                            color = p.muted
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Type this address into a PC file manager on the same Wi‑Fi network.",
                            fontSize = 12.sp,
                            color = p.muted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(top = 36.dp)) {
                    Text(
                        "Turn the server on to share Internal storage over your Wi‑Fi network.",
                        color = p.muted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun SegmentedOptionRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    val p = LocalGlimpsePalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = p.ink, modifier = Modifier.weight(1f))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x28808080))
                .padding(3.dp)
        ) {
            options.forEachIndexed { idx, text ->
                val active = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (active) p.cardFill else Color.Transparent)
                        .clickable { onSelect(idx) }
                        .padding(horizontal = 11.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = text,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) p.accent else p.ink,
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun SwitchOptionRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val p = LocalGlimpsePalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = p.ink)
            if (subtitle != null) {
                Text(subtitle, fontSize = 11.sp, color = p.muted)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SliderOptionColumn(
    title: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    val p = LocalGlimpsePalette.current
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = p.ink, modifier = Modifier.weight(1f))
            Text(valueLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.accent)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range
        )
    }
}

private enum class SettingsSection(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accentColor: Color
) {
    Appearance(
        title = "Appearance & Glassmorphism",
        subtitle = "Theme, app font, wallpaper, glass blur & accent",
        icon = BrokenIcons.Palette,
        accentColor = Color(0xFF38BDF8)
    ),
    Layout(
        title = "Layout & Navigation",
        subtitle = "Start screen, grid columns, density & home bars",
        icon = BrokenIcons.GridView,
        accentColor = Color(0xFF818CF8)
    ),
    Behavior(
        title = "Storage & Behavior",
        subtitle = "Hidden files, extensions, folder sizes & Recycle Bin",
        icon = BrokenIcons.Folder,
        accentColor = Color(0xFF29D3A3)
    ),
    PowerTools(
        title = "Power Tools & FTP",
        subtitle = "Private Wallet, FTP server & archive defaults",
        icon = BrokenIcons.Wifi,
        accentColor = Color(0xFFFFB84D)
    ),
    Advanced(
        title = "Advanced & Maintenance",
        subtitle = "Root (Shizuku), storage permission & cache",
        icon = BrokenIcons.Build,
        accentColor = Color(0xFFFF5D8F)
    ),
    AppAndDeveloper(
        title = "App & Developer",
        subtitle = "Glimpse version, build info & Dhruvil Govani",
        icon = BrokenIcons.Info,
        accentColor = Color(0xFFB57BFF)
    )
}

@Composable
fun SettingsOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    val s = vm.settings
    var activeSection by remember { mutableStateOf<SettingsSection?>(null) }
    var showRomanizeSheet by remember { mutableStateOf(false) }
    var showFontSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = activeSection != null) {
        activeSection = null
    }

    val hues = listOf(200f, 265f, 330f, 25f, 150f)
    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            vm.setCustomWallpaperFromUri(uri)
        }
    }
    val fontPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            vm.importCustomFontFromUri(uri)
        }
    }

    OverlayShell(
        title = activeSection?.title ?: "Settings",
        vm = vm,
        onBack = {
            if (activeSection != null) {
                activeSection = null
            } else {
                vm.popOverlay()
            }
        }
    ) {
        AnimatedContent(
            targetState = activeSection,
            transitionSpec = {
                if (targetState != null) {
                    (slideInHorizontally { it / 6 } + fadeIn()) togetherWith
                        (slideOutHorizontally { -it / 6 } + fadeOut())
                } else {
                    (slideInHorizontally { -it / 6 } + fadeIn()) togetherWith
                        (slideOutHorizontally { it / 6 } + fadeOut())
                }
            },
            label = "settingsSectionNav",
            modifier = Modifier.fillMaxSize()
        ) { section ->
            when (section) {
                null -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp)
                    ) {
                        SettingsSection.entries.forEach { item ->
                            val interaction = remember { MutableInteractionSource() }
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .springPress(interaction, 0.97f)
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        onClick = { activeSection = item }
                                    )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 14.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(item.accentColor.copy(alpha = 0.20f))
                                    ) {
                                        Icon(
                                            imageVector = item.icon,
                                            contentDescription = null,
                                            tint = item.accentColor,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.title,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = p.ink
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = item.subtitle,
                                            fontSize = 12.sp,
                                            color = p.muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = BrokenIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = p.muted,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                SettingsSection.Appearance -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp)
                    ) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(16.dp)) {
                                SegmentedOptionRow(
                                    label = "Theme",
                                    options = ThemeMode.entries.map { it.label },
                                    selectedIndex = ThemeMode.entries.indexOf(s.theme).coerceAtLeast(0),
                                    onSelect = { idx -> vm.updateSettings(s.copy(theme = ThemeMode.entries[idx])) }
                                )

                                val activeFontLabel = if (s.appFont == AppFont.Custom && !s.customFontName.isNullOrBlank()) {
                                    "${s.customFontName} (.ttf)"
                                } else {
                                    s.appFont.label
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x1E808080))
                                        .clickable { showFontSheet = true }
                                        .padding(horizontal = 12.dp, vertical = 12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("App font", fontWeight = FontWeight.SemiBold, color = p.ink)
                                        Text(
                                            text = activeFontLabel,
                                            fontSize = 12.sp,
                                            color = p.accent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = BrokenIcons.ChevronRight,
                                        contentDescription = "Choose app font",
                                        tint = p.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Wallpaper", color = p.ink, modifier = Modifier.weight(1f))
                                        if (s.customWallpaperPath != null) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .background(Color(0x26808080))
                                                    .clickable { vm.clearCustomWallpaper() }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text("Reset", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
                                            }
                                        }
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(11.dp))
                                                .background(p.accentSoft)
                                                .border(1.dp, p.accent, RoundedCornerShape(11.dp))
                                                .clickable { imagePicker.launch("image/*") }
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Icon(BrokenIcons.Image, contentDescription = null, tint = p.accent, modifier = Modifier.size(15.dp))
                                            Text("Choose photo", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.accent)
                                        }
                                    }

                                    WallpaperStyle.entries.chunked(3).forEach { rowStyles ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            rowStyles.forEach { style ->
                                                val active = s.customWallpaperPath == null && s.wallpaper == style
                                                val swatchColors = wallpaperPreviewColors(style, p.isDark)
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(13.dp))
                                                        .background(if (active) p.accentSoft else Color(0x22808080))
                                                        .border(
                                                            width = if (active) 1.5.dp else 1.dp,
                                                            color = if (active) p.accent else Color.Transparent,
                                                            shape = RoundedCornerShape(13.dp)
                                                        )
                                                        .clickable {
                                                            vm.clearCustomWallpaper()
                                                            vm.updateSettings(s.copy(wallpaper = style, customWallpaperPath = null))
                                                        }
                                                        .padding(horizontal = 9.dp, vertical = 8.dp)
                                                ) {
                                                    Box(
                                                        modifier = Modifier
                                                            .size(16.dp)
                                                            .clip(CircleShape)
                                                            .background(Brush.linearGradient(swatchColors))
                                                            .border(0.8.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                                                    )
                                                    Text(
                                                        text = style.label,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (active) p.accent else p.ink,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (s.customWallpaperPath != null) {
                                    SliderOptionColumn(
                                        title = "Wallpaper dim",
                                        valueLabel = "${(s.wallpaperDim * 100).roundToInt()}%",
                                        value = s.wallpaperDim,
                                        range = 0f..0.65f,
                                        onValueChange = { vm.updateSettings(s.copy(wallpaperDim = it)) }
                                    )
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Glass style", color = p.ink)
                                    val glassPresets = listOf(
                                        Triple("Clear Liquid", 2f to 0.24f, 1.05f),
                                        Triple("Soft Liquid", 6f to 0.36f, 0.85f),
                                        Triple("Frosted", 18f to 0.60f, 0.45f)
                                    )
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        glassPresets.forEach { (label, pair, refr) ->
                                            val active = kotlin.math.abs(s.blurRadius - pair.first) < 1.5f &&
                                                kotlin.math.abs(s.glassOpacity - pair.second) < 0.06f &&
                                                kotlin.math.abs(s.glassRefraction - refr) < 0.12f
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (active) p.accentSoft else Color(0x22808080))
                                                    .border(
                                                        width = if (active) 1.4.dp else 1.dp,
                                                        color = if (active) p.accent else Color.Transparent,
                                                        shape = RoundedCornerShape(12.dp)
                                                    )
                                                    .clickable {
                                                        vm.updateSettings(
                                                            s.copy(
                                                                blurRadius = pair.first,
                                                                glassOpacity = pair.second,
                                                                glassRefraction = refr
                                                            )
                                                        )
                                                    }
                                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                                            ) {
                                                Text(
                                                    text = label,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (active) p.accent else p.ink,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }

                                SliderOptionColumn(
                                    title = "Liquid refraction",
                                    valueLabel = "${(s.glassRefraction * 100).roundToInt()}%",
                                    value = s.glassRefraction,
                                    range = 0f..1.20f,
                                    onValueChange = { vm.updateSettings(s.copy(glassRefraction = it)) }
                                )

                                SliderOptionColumn(
                                    title = "Glass blur",
                                    valueLabel = "${s.blurRadius.roundToInt()} dp",
                                    value = s.blurRadius,
                                    range = 0f..36f,
                                    onValueChange = { vm.updateSettings(s.copy(blurRadius = it)) }
                                )

                                SliderOptionColumn(
                                    title = "Glass opacity",
                                    valueLabel = "${(s.glassOpacity * 100).roundToInt()}%",
                                    value = s.glassOpacity,
                                    range = 0.10f..0.95f,
                                    onValueChange = { vm.updateSettings(s.copy(glassOpacity = it)) }
                                )

                                SegmentedOptionRow(
                                    label = "Corner style",
                                    options = CornerStyle.entries.map { it.label },
                                    selectedIndex = CornerStyle.entries.indexOf(s.cornerStyle).coerceAtLeast(0),
                                    onSelect = { idx -> vm.updateSettings(s.copy(cornerStyle = CornerStyle.entries[idx])) }
                                )

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Accent presets", color = p.ink, modifier = Modifier.weight(1f))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        hues.forEach { h ->
                                            val active = kotlin.math.abs(s.accentHue - h) < 2f
                                            Box(
                                                modifier = Modifier
                                                    .size(28.dp)
                                                    .clip(CircleShape)
                                                    .background(Color.hsl(h, 0.90f, 0.55f))
                                                    .border(
                                                        width = if (active) 3.dp else 0.dp,
                                                        color = if (active) p.ink else Color.Transparent,
                                                        shape = CircleShape
                                                    )
                                                    .clickable { vm.updateSettings(s.copy(accentHue = h)) }
                                            )
                                        }
                                    }
                                }

                                SliderOptionColumn(
                                    title = "Custom accent hue",
                                    valueLabel = "${s.accentHue.roundToInt()}°",
                                    value = s.accentHue,
                                    range = 0f..360f,
                                    onValueChange = { vm.updateSettings(s.copy(accentHue = it)) }
                                )

                                SliderOptionColumn(
                                    title = "Lyrics font size",
                                    valueLabel = "${(s.lyricsFontScale * 100).roundToInt()}%",
                                    value = s.lyricsFontScale,
                                    range = 0.75f..1.50f,
                                    onValueChange = { vm.updateSettings(s.copy(lyricsFontScale = it)) }
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x1E808080))
                                        .clickable { showRomanizeSheet = true }
                                        .padding(horizontal = 12.dp, vertical = 12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Romanize lyrics", fontWeight = FontWeight.SemiBold, color = p.ink)
                                        Text(
                                            text = s.romanizeMode.label,
                                            fontSize = 12.sp,
                                            color = p.accent
                                        )
                                    }
                                    Icon(
                                        imageVector = BrokenIcons.ChevronRight,
                                        contentDescription = "Choose romanize mode",
                                        tint = p.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                SettingsSection.Layout -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp)
                    ) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                                SegmentedOptionRow(
                                    label = "Start screen",
                                    options = listOf("Home", "Browse"),
                                    selectedIndex = s.defaultTab.coerceIn(0, 1),
                                    onSelect = { idx -> vm.updateSettings(s.copy(defaultTab = idx)) }
                                )

                                SegmentedOptionRow(
                                    label = "Grid columns",
                                    options = listOf("2 cols", "3 cols"),
                                    selectedIndex = if (s.gridColumns == 3) 1 else 0,
                                    onSelect = { idx -> vm.updateSettings(s.copy(gridColumns = if (idx == 1) 3 else 2)) }
                                )

                                SwitchOptionRow(
                                    title = "Compact list density",
                                    subtitle = "Fit more files on screen in list view",
                                    checked = s.compactRows,
                                    onCheckedChange = { vm.updateSettings(s.copy(compactRows = it)) }
                                )

                                SwitchOptionRow(
                                    title = "Home recent carousel",
                                    checked = s.showRecentCarousel,
                                    onCheckedChange = { vm.updateSettings(s.copy(showRecentCarousel = it)) }
                                )

                                SwitchOptionRow(
                                    title = "Home pinned folders bar",
                                    checked = s.showPinnedBar,
                                    onCheckedChange = { vm.updateSettings(s.copy(showPinnedBar = it)) }
                                )
                            }
                        }
                    }
                }

                SettingsSection.Behavior -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp)
                    ) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                                SwitchOptionRow(
                                    title = "Show hidden files",
                                    subtitle = "Display dotfiles and hidden directories",
                                    checked = s.showHidden,
                                    onCheckedChange = { vm.updateSettings(s.copy(showHidden = it)) }
                                )

                                SwitchOptionRow(
                                    title = "Show file extensions",
                                    subtitle = "Show suffixes like .pdf, .apk, .mp4",
                                    checked = s.showFileExtensions,
                                    onCheckedChange = { vm.updateSettings(s.copy(showFileExtensions = it)) }
                                )

                                SwitchOptionRow(
                                    title = "Calculate folder sizes",
                                    subtitle = "Compute recursive size in Browse",
                                    checked = s.computeFolderSizes,
                                    onCheckedChange = { vm.updateSettings(s.copy(computeFolderSizes = it)) }
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SliderOptionColumn(
                                        title = "Large files threshold",
                                        valueLabel = formatLargeFileThreshold(s.largeFileMinMb),
                                        value = s.largeFileMinMb.toFloat().coerceIn(25f, 1024f),
                                        range = 25f..1024f,
                                        onValueChange = { raw ->
                                            val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(25, 1024)
                                            vm.updateSettings(s.copy(largeFileMinMb = snapped))
                                        }
                                    )
                                    val presets = listOf(25, 50, 100, 250, 500, 1024)
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        presets.forEach { mb ->
                                            val active = s.largeFileMinMb == mb
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(if (active) p.accentSoft else Color(0x22808080))
                                                    .border(
                                                        width = if (active) 1.2.dp else 1.dp,
                                                        color = if (active) p.accent else Color.Transparent,
                                                        shape = RoundedCornerShape(10.dp)
                                                    )
                                                    .clickable { vm.updateSettings(s.copy(largeFileMinMb = mb)) }
                                                    .padding(vertical = 6.dp)
                                            ) {
                                                Text(
                                                    text = if (mb == 1024) "1 GB" else "${mb}M",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (active) p.accent else p.ink,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }

                                SwitchOptionRow(
                                    title = "Confirm before delete",
                                    subtitle = "Ask confirmation before moving to Recycle Bin",
                                    checked = s.confirmBeforeDelete,
                                    onCheckedChange = { vm.updateSettings(s.copy(confirmBeforeDelete = it)) }
                                )

                                SegmentedOptionRow(
                                    label = "Empty bin after",
                                    options = listOf("7 d", "14 d", "30 d"),
                                    selectedIndex = listOf(7, 14, 30).indexOf(s.binRetentionDays).let { if (it >= 0) it else 1 },
                                    onSelect = { idx -> vm.updateSettings(s.copy(binRetentionDays = listOf(7, 14, 30)[idx])) }
                                )
                            }
                        }
                    }
                }

                SettingsSection.PowerTools -> {
                    var showPasskeySetup by remember { mutableStateOf(false) }
                    var isChangingPasskey by remember { mutableStateOf(false) }
                    var showPasskeyVerify by remember { mutableStateOf(false) }

                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp)
                    ) {
                        // Private Wallet Card (On/Off toggle, Passkey Setup, Private Wallet > chip)
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                                Text("Private Wallet", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)

                                SwitchOptionRow(
                                    title = "Enable Private Wallet",
                                    subtitle = "Hide files in an isolated passkey-protected vault",
                                    checked = s.privateWalletEnabled,
                                    onCheckedChange = { enable ->
                                        if (enable && !vm.hasWalletPasskey) {
                                            isChangingPasskey = false
                                            showPasskeySetup = true
                                        } else {
                                            vm.setPrivateWalletEnabled(enable)
                                        }
                                    }
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x1E808080))
                                        .clickable {
                                            isChangingPasskey = vm.hasWalletPasskey
                                            showPasskeySetup = true
                                        }
                                        .padding(horizontal = 12.dp, vertical = 11.dp)
                                ) {
                                    Icon(
                                        imageVector = if (vm.hasWalletPasskey) BrokenIcons.Lock else BrokenIcons.LockOpen,
                                        contentDescription = null,
                                        tint = p.ink,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (vm.hasWalletPasskey) "Change passkey" else "Setup passkey",
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = p.ink
                                        )
                                        Text(
                                            text = if (vm.hasWalletPasskey) "Passkey is configured" else "Required before opening wallet",
                                            fontSize = 11.5.sp,
                                            color = p.muted
                                        )
                                    }
                                    Icon(
                                        imageVector = BrokenIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = p.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                if (s.privateWalletEnabled) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(16.dp))
                                            .background(p.accentSoft)
                                            .border(1.2.dp, p.accent, RoundedCornerShape(16.dp))
                                            .clickable {
                                                if (!vm.hasWalletPasskey) {
                                                    isChangingPasskey = false
                                                    showPasskeySetup = true
                                                } else {
                                                    showPasskeyVerify = true
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 13.dp)
                                    ) {
                                        Icon(
                                            imageVector = BrokenIcons.Lock,
                                            contentDescription = null,
                                            tint = p.accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "Private Wallet",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = p.accent,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = BrokenIcons.ChevronRight,
                                            contentDescription = "Open Private Wallet",
                                            tint = p.accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        if (showPasskeySetup) {
                            WalletPasskeySetupDialog(
                                isChanging = isChangingPasskey,
                                vm = vm,
                                onDismiss = { showPasskeySetup = false },
                                onSuccess = { showPasskeySetup = false }
                            )
                        }

                        if (showPasskeyVerify) {
                            WalletPasskeyVerifyDialog(
                                vm = vm,
                                onDismiss = { showPasskeyVerify = false },
                                onVerified = {
                                    showPasskeyVerify = false
                                    vm.openOverlay(OverlayScreen.PrivateWallet)
                                }
                            )
                        }

                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
                                var portText by remember { mutableStateOf(s.ftpPort.toString()) }
                                LaunchedEffect(s.ftpPort) {
                                    if (portText.isNotEmpty() && portText.toIntOrNull() != s.ftpPort) {
                                        portText = s.ftpPort.toString()
                                    }
                                }
                                val parsedPort = portText.toIntOrNull()
                                val portInvalid = portText.isNotEmpty() && (parsedPort == null || parsedPort !in 1024..65535)
                                OutlinedTextField(
                                    value = portText,
                                    onValueChange = { v ->
                                        val digits = v.filter { it.isDigit() }.take(5)
                                        portText = digits
                                        val num = digits.toIntOrNull()
                                        if (num != null && num in 1024..65535) {
                                            vm.updateSettings(s.copy(ftpPort = num))
                                        }
                                    },
                                    label = { Text("FTP port (1024–65535)") },
                                    isError = portInvalid,
                                    supportingText = if (portInvalid) {
                                        { Text("Enter a port between 1024 and 65535", fontSize = 11.sp) }
                                    } else null,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = s.ftpUser,
                                    onValueChange = { vm.updateSettings(s.copy(ftpUser = it)) },
                                    label = { Text("FTP user") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = s.ftpPass,
                                    onValueChange = { vm.updateSettings(s.copy(ftpPass = it)) },
                                    label = { Text("FTP password") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = s.extractDest,
                                    onValueChange = { vm.updateSettings(s.copy(extractDest = it)) },
                                    label = { Text("Default extract folder") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                SettingsSection.Advanced -> {
                    val shizukuStatus = vm.shizukuState
                    val ctxAdv = LocalContext.current
                    LaunchedEffect(Unit) {
                        vm.refreshShizukuStatus()
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp)
                    ) {
                        // Root Access via Shizuku Card
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                                SwitchOptionRow(
                                    title = "Root mode (Shizuku)",
                                    subtitle = "Browse / root filesystem, Android/data & OBB via Shizuku",
                                    checked = s.rootModeEnabled,
                                    onCheckedChange = { enabled -> vm.setRootModeEnabled(enabled) }
                                )

                                val (statusText, statusColor) = when (shizukuStatus) {
                                    ShizukuConnectionState.ConnectedRoot -> "Connected · Root (UID 0)" to Color(0xFF17B88A)
                                    ShizukuConnectionState.ConnectedShell -> "Connected · ADB (UID 2000)" to Color(0xFFF59E0B)
                                    ShizukuConnectionState.Connecting -> "Connecting to Shizuku..." to p.accent
                                    ShizukuConnectionState.PermissionRequired -> "Permission required" to Color(0xFFF59E0B)
                                    ShizukuConnectionState.NotRunning -> "Shizuku not running" to Color(0xFFE5484D)
                                    ShizukuConnectionState.NotInstalled -> "Shizuku not installed" to Color(0xFFE5484D)
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Shizuku status", fontSize = 13.sp, color = p.muted)
                                    Text(
                                        text = statusText,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = statusColor
                                    )
                                }

                                if (s.rootModeEnabled) {
                                    when (shizukuStatus) {
                                        ShizukuConnectionState.ConnectedRoot,
                                        ShizukuConnectionState.ConnectedShell -> {
                                            if (shizukuStatus == ShizukuConnectionState.ConnectedShell) {
                                                Text(
                                                    text = "Shizuku is running via ADB (Android/data & OBB unlocked). Start Shizuku with Root/Sui for full / root access.",
                                                    fontSize = 11.sp,
                                                    color = p.muted
                                                )
                                            }
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(p.accentSoft)
                                                    .border(1.dp, p.accent, RoundedCornerShape(14.dp))
                                                    .clickable { vm.openRootBrowser() }
                                                    .padding(vertical = 10.dp)
                                            ) {
                                                Text("Browse Root (/)", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.accent)
                                            }
                                        }
                                        ShizukuConnectionState.PermissionRequired -> {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(p.accentSoft)
                                                    .border(1.dp, p.accent, RoundedCornerShape(14.dp))
                                                    .clickable { vm.authorizeShizuku() }
                                                    .padding(vertical = 10.dp)
                                            ) {
                                                Text("Authorize Shizuku", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.accent)
                                            }
                                        }
                                        ShizukuConnectionState.NotRunning -> {
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(p.accentSoft)
                                                        .border(1.dp, p.accent, RoundedCornerShape(14.dp))
                                                        .clickable { vm.openShizukuApp() }
                                                        .padding(vertical = 10.dp)
                                                ) {
                                                    Text("Open Shizuku", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.accent)
                                                }
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .weight(0.6f)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(Color(0x22808080))
                                                        .border(1.dp, p.cardBorder, RoundedCornerShape(14.dp))
                                                        .clickable { vm.refreshShizukuStatus() }
                                                        .padding(vertical = 10.dp)
                                                ) {
                                                    Text("Retry", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                                                }
                                            }
                                        }
                                        ShizukuConnectionState.NotInstalled -> {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(p.accentSoft)
                                                    .border(1.dp, p.accent, RoundedCornerShape(14.dp))
                                                    .clickable {
                                                        try {
                                                            val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/"))
                                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                            ctxAdv.startActivity(i)
                                                        } catch (_: Exception) {
                                                            vm.showToast("Could not open link")
                                                        }
                                                    }
                                                    .padding(vertical = 10.dp)
                                            ) {
                                                Text("Download Shizuku", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.accent)
                                            }
                                        }
                                        ShizukuConnectionState.Connecting -> Unit
                                    }
                                }
                            }
                        }

                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("All files access", fontWeight = FontWeight.SemiBold, color = p.ink)
                                        Text("MANAGE_EXTERNAL_STORAGE", fontSize = 11.sp, color = p.muted)
                                    }
                                    Text(
                                        text = if (vm.hasAccess) "Granted" else "Required",
                                        fontWeight = FontWeight.Bold,
                                        color = if (vm.hasAccess) Color(0xFF17B88A) else Color(0xFFE5484D)
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Thumbnail memory cache", color = p.ink)
                                        Text(
                                            text = if (vm.thumbCacheBytes > 0L) "${formatBytes(vm.thumbCacheBytes)} cached" else "Empty",
                                            fontSize = 11.sp,
                                            color = p.muted
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(p.accentSoft)
                                            .clickable { vm.clearThumbnailCache() }
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text("Clear cache", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.accent)
                                    }
                                }

                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x22E5484D))
                                        .border(1.dp, Color(0x55E5484D), RoundedCornerShape(14.dp))
                                        .clickable { vm.resetAllSettings() }
                                        .padding(vertical = 11.dp)
                                ) {
                                    Text("Reset all settings to defaults", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE5484D))
                                }
                            }
                        }
                    }
                }

                SettingsSection.AppAndDeveloper -> {
                    AppAndDeveloperMenu(vm = vm)
                }
            }
        }

        if (showRomanizeSheet) {
            RomanizeLyricsBottomSheet(
                currentMode = s.romanizeMode,
                onSelectMode = { mode ->
                    vm.updateSettings(s.copy(romanizeMode = mode))
                    showRomanizeSheet = false
                },
                onDismiss = { showRomanizeSheet = false },
                useMusicPlayerFont = false
            )
        }

        if (showFontSheet) {
            AppFontBottomSheet(
                currentFont = s.appFont,
                customFontPath = s.customFontPath,
                customFontName = s.customFontName,
                onSelectBuiltIn = { font ->
                    vm.selectAppFont(font)
                    showFontSheet = false
                },
                onSelectCustom = {
                    if (!s.customFontPath.isNullOrEmpty()) {
                        vm.selectAppFont(AppFont.Custom)
                        showFontSheet = false
                    } else {
                        showFontSheet = false
                        fontPicker.launch(arrayOf("font/ttf", "application/x-font-ttf", "application/font-sfnt", "application/octet-stream", "*/*"))
                    }
                },
                onImportTtf = {
                    showFontSheet = false
                    fontPicker.launch(arrayOf("font/ttf", "application/x-font-ttf", "application/font-sfnt", "application/octet-stream", "*/*"))
                },
                onRemoveCustom = {
                    vm.clearCustomFont()
                },
                onDismiss = { showFontSheet = false }
            )
        }
    }
}

@Composable
private fun AppAndDeveloperMenu(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    val ctx = LocalContext.current

    val versionName = vm.installedVersionName
    val versionCode = vm.installedVersionCode

    LaunchedEffect(Unit) {
        if (!vm.hasFetchedReleaseSuccessfully && !vm.isCheckingUpdate) {
            vm.checkForAppUpdate(silent = true)
        }
        vm.refreshTotalDownloads()
    }

    fun openExternalUrl(url: String) {
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(intent)
        } catch (_: Exception) {
            vm.showToast("Could not open link")
        }
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 28.dp)
    ) {
        // 1. App Identity Hero Card (Logo + Name + GitHub Release Version Chip)
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 22.dp)
            ) {
                // Crisp vector Glimpse adaptive launcher icon
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(78.dp * LocalGlimpseMetrics.current.scale)
                        .clip(RoundedCornerShape(22.dp))
                        .border(1.2.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        drawRect(
                            brush = Brush.linearGradient(
                                listOf(
                                    Color(0xFF0E1F4A),
                                    Color(0xFF251A5E),
                                    Color(0xFF07404A)
                                ),
                                start = Offset.Zero,
                                end = Offset(w, h)
                            )
                        )
                        val sx = w / 108f
                        val sy = h / 108f
                        val folderPath = Path().apply {
                            moveTo(30f * sx, 38f * sy)
                            cubicTo(30f * sx, 34.7f * sy, 32.7f * sx, 32f * sy, 36f * sx, 32f * sy)
                            lineTo(48f * sx, 32f * sy)
                            lineTo(53f * sx, 37f * sy)
                            lineTo(72f * sx, 37f * sy)
                            cubicTo(75.3f * sx, 37f * sy, 78f * sx, 39.7f * sy, 78f * sx, 43f * sy)
                            lineTo(78f * sx, 70f * sy)
                            cubicTo(78f * sx, 73.3f * sy, 75.3f * sx, 76f * sy, 72f * sx, 76f * sy)
                            lineTo(36f * sx, 76f * sy)
                            cubicTo(32.7f * sx, 76f * sy, 30f * sx, 73.3f * sy, 30f * sx, 70f * sy)
                            close()
                        }
                        drawPath(
                            path = folderPath,
                            brush = Brush.linearGradient(
                                listOf(Color(0xAA38BDF8), Color(0x77818CF8)),
                                start = Offset(30f * sx, 32f * sy),
                                end = Offset(78f * sx, 76f * sy)
                            )
                        )
                        drawPath(
                            path = folderPath,
                            color = Color(0xCCFFFFFF),
                            style = Stroke(width = 2.2f * sx)
                        )
                        val frontSheet = Path().apply {
                            addRoundRect(
                                RoundRect(
                                    left = 30f * sx,
                                    top = 46f * sy,
                                    right = 78f * sx,
                                    bottom = 76f * sy,
                                    topLeftCornerRadius = CornerRadius(4f * sx, 4f * sy),
                                    topRightCornerRadius = CornerRadius(4f * sx, 4f * sy),
                                    bottomRightCornerRadius = CornerRadius(6f * sx, 6f * sy),
                                    bottomLeftCornerRadius = CornerRadius(6f * sx, 6f * sy)
                                )
                            )
                        }
                        drawPath(path = frontSheet, color = Color(0x40FFFFFF))
                    }
                }

                Text(
                    text = "Glimpse",
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.ink
                )

                Text(
                    text = "Liquid-glass file manager & Hi-Res music player",
                    fontSize = 13.sp,
                    color = p.muted,
                    textAlign = TextAlign.Center
                )

                // Version Chips (GitHub Release tag + Build #)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(p.accentSoft)
                            .border(1.dp, p.accent, CircleShape)
                            .clickable { openExternalUrl("https://github.com/DhruvilGovani/Glimpse/releases") }
                            .padding(horizontal = 13.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = BrokenIcons.Verified,
                            contentDescription = null,
                            tint = p.accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "v$versionName",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.accent
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color(0x22808080))
                            .border(1.dp, p.cardBorder, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        val dlCount = vm.totalGlimpseDownloads
                        val buildLabel = if (dlCount != null) {
                            "Build #$versionCode · ${AppUpdateManager.formatDownloadCount(dlCount)} downloads"
                        } else {
                            "Build #$versionCode"
                        }
                        Text(
                            text = buildLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.ink,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // 1b. In-Built GitHub Release Updater Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            val rel = vm.latestRelease
            val hasUpdate = vm.isUpdateAvailable
            val isDownloaded = rel != null &&
                vm.downloadedApkFile?.isFile == true &&
                vm.downloadedApkVersion == rel.versionName

            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("App Updates", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
                    if (hasUpdate && rel != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.accentSoft)
                                .border(1.dp, p.accent, CircleShape)
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "New · ${rel.tagName}",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.accent
                            )
                        }
                    }
                }

                val statusTitle = when {
                    vm.isDownloadingUpdate -> "Downloading ${rel?.tagName ?: "update"}..."
                    vm.isCheckingUpdate -> "Checking GitHub releases..."
                    hasUpdate && rel != null -> "Glimpse ${rel.tagName} is available"
                    rel != null -> "You're on the latest release (${rel.tagName})"
                    vm.updateCheckError != null -> vm.updateCheckError!!
                    else -> "Check GitHub for the latest APK release"
                }
                val statusSub = when {
                    vm.isDownloadingUpdate -> {
                        val pct = (vm.updateDownloadProgress * 100f).roundToInt().coerceIn(0, 100)
                        val dlStr = formatBytes(vm.updateDownloadedBytes.coerceAtLeast(1024L))
                        val totStr = if (vm.updateTotalBytes > 0L) " / ${formatBytes(vm.updateTotalBytes)}" else ""
                        "$pct% · $dlStr$totStr"
                    }
                    hasUpdate && rel != null -> {
                        val sz = if (rel.apkSizeBytes > 0L) "${formatBytes(rel.apkSizeBytes)} · " else ""
                        "${sz}Installed: v$versionName"
                    }
                    else -> "Installed: v$versionName (Build #$versionCode)"
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(statusTitle, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink)
                    Text(statusSub, fontSize = 12.sp, color = p.muted)
                }

                if (hasUpdate && rel != null && rel.changelog.isNotEmpty() && !vm.isDownloadingUpdate) {
                    Text(
                        text = rel.changelog,
                        fontSize = 12.sp,
                        color = p.muted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (vm.isDownloadingUpdate) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(Color(0x30808080))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(vm.updateDownloadProgress.coerceIn(0.04f, 1f))
                                .height(8.dp)
                                .clip(CircleShape)
                                .background(p.accent)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (hasUpdate && rel != null) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.accentSoft)
                                .border(1.dp, p.accent, RoundedCornerShape(14.dp))
                                .clickable(enabled = !vm.isDownloadingUpdate) {
                                    vm.downloadAndInstallUpdate()
                                }
                                .padding(vertical = 11.dp, horizontal = 10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.Download,
                                    contentDescription = null,
                                    tint = p.accent,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = when {
                                        vm.isDownloadingUpdate -> "Downloading..."
                                        isDownloaded -> "Install APK"
                                        else -> "Download & Install"
                                    },
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.accent
                                )
                            }
                        }
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(if (hasUpdate) 0.55f else 1f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x22808080))
                            .border(1.dp, p.cardBorder, RoundedCornerShape(14.dp))
                            .clickable(enabled = !vm.isCheckingUpdate && !vm.isDownloadingUpdate) {
                                vm.checkForAppUpdate(silent = false)
                            }
                            .padding(vertical = 11.dp, horizontal = 10.dp)
                    ) {
                        Text(
                            text = if (vm.isCheckingUpdate) "Checking..." else if (hasUpdate) "Recheck" else "Check for updates",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.ink
                        )
                    }
                }

                SwitchOptionRow(
                    title = "Never prompt on Home",
                    subtitle = "Hide update popups on the Home screen",
                    checked = vm.settings.suppressHomeUpdatePrompt,
                    onCheckedChange = { suppress ->
                        vm.updateSettings(vm.settings.copy(suppressHomeUpdatePrompt = suppress))
                    }
                )
            }
        }

        // 2. App Details Card
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
                Text("About Glimpse", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)

                AboutDetailRow(label = "Package", value = ctx.packageName)
                AboutDetailRow(label = "Framework", value = "Native Kotlin · Jetpack Compose")
                AboutDetailRow(label = "Media Engine", value = "Hi-Res FLAC/PCM · Word-Sync Lyrics")
                AboutDetailRow(
                    label = "GitHub Repo",
                    value = "DhruvilGovani/Glimpse",
                    valueColor = p.accent,
                    onClick = { openExternalUrl("https://github.com/DhruvilGovani/Glimpse") }
                )
            }
        }

        // 3. Sole Developer Card & Social Handles
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                Text("Sole Developer", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(50.dp * LocalGlimpseMetrics.current.scale)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        p.accent,
                                        Color.hsl((vm.settings.accentHue + 55f) % 360f, 0.88f, 0.56f)
                                    )
                                )
                            )
                    ) {
                        Text(
                            text = "DG",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Dhruvil Govani",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.ink
                        )
                        Text(
                            text = "Creator, Designer & Android Developer",
                            fontSize = 12.sp,
                            color = p.muted
                        )
                    }
                }

                // Social & Code Handles
                DeveloperHandleTile(
                    icon = BrokenIcons.Code,
                    platform = "GitHub",
                    handle = "DhruvilGovani",
                    accentColor = Color(0xFF818CF8),
                    onClick = { openExternalUrl("https://github.com/DhruvilGovani") }
                )

                DeveloperHandleTile(
                    icon = BrokenIcons.Send,
                    platform = "Telegram",
                    handle = "@DhruvilGovani",
                    accentColor = Color(0xFF29B6F6),
                    onClick = { openExternalUrl("https://t.me/DhruvilGovani") }
                )

                DeveloperHandleTile(
                    icon = BrokenIcons.AlternateEmail,
                    platform = "Instagram",
                    handle = "@pvtt_dhruvil",
                    accentColor = Color(0xFFF06292),
                    onClick = { openExternalUrl("https://instagram.com/pvtt_dhruvil") }
                )
            }
        }
    }
}

@Composable
private fun AboutDetailRow(
    label: String,
    value: String,
    valueColor: Color? = null,
    onClick: (() -> Unit)? = null
) {
    val p = LocalGlimpsePalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onClick)
                        .padding(vertical = 3.dp)
                } else {
                    Modifier.padding(vertical = 2.dp)
                }
            )
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            color = p.muted,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = valueColor ?: p.ink
        )
        if (onClick != null) {
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = BrokenIcons.OpenInNew,
                contentDescription = null,
                tint = valueColor ?: p.accent,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun DeveloperHandleTile(
    icon: ImageVector,
    platform: String,
    handle: String,
    accentColor: Color,
    onClick: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val interaction = remember { MutableInteractionSource() }
    GlassCard(
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .springPress(interaction, 0.97f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp)
        ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(accentColor.copy(alpha = 0.20f))
        ) {
            Icon(
                imageVector = icon,
                contentDescription = platform,
                tint = accentColor,
                modifier = Modifier.size(19.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = platform,
                fontSize = 12.sp,
                color = p.muted
            )
            Text(
                text = handle,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = p.ink
            )
        }
        Icon(
            imageVector = BrokenIcons.OpenInNew,
            contentDescription = "Open $platform",
            tint = p.muted,
            modifier = Modifier.size(17.dp)
        )
        }
    }
}

@Composable
fun ZipInspectorOverlayScreen(item: FileItem, vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    OverlayShell(title = item.name, vm = vm, onBack = { vm.popOverlay() }) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = "${vm.zipEntries.size} items, ${formatBytes(item.size)} compressed",
                fontSize = 13.sp,
                color = p.muted
            )
            Spacer(Modifier.height(10.dp))

            if (vm.zipEntries.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Text("Empty or unsupported archive format (supports .zip).", color = p.muted, textAlign = TextAlign.Center)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(vm.zipEntries) { entry ->
                        GlassCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                Icon(
                                    imageVector = if (entry.isDir) BrokenIcons.Folder else BrokenIcons.Archive,
                                    contentDescription = null,
                                    tint = p.accent
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(entry.name, fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(if (entry.isDir) "Folder" else formatBytes(entry.size), fontSize = 12.sp, color = p.muted)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            vm.popOverlay()
                            vm.extractArchive(item, extractHere = true)
                        }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 13.dp)
                    ) {
                        Text("Extract here", fontWeight = FontWeight.Bold, color = p.ink)
                    }
                }
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    selected = true,
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            vm.popOverlay()
                            vm.extractArchive(item, extractHere = false)
                        }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 13.dp)
                    ) {
                        Text("Extract to ${vm.settings.extractDest}", fontWeight = FontWeight.Bold, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}


@Composable
fun ImagePreviewOverlayScreen(item: FileItem, vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    var bitmap by remember(item.fullRelativePath, item.modifiedMs) { mutableStateOf<Bitmap?>(null) }
    var isLoading by remember(item.fullRelativePath, item.modifiedMs) { mutableStateOf(true) }
    var scale by remember(item.fullRelativePath) { mutableStateOf(1f) }
    var offset by remember(item.fullRelativePath) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(item.fullRelativePath, item.modifiedMs) {
        isLoading = true
        bitmap = vm.getFullImage(item)
        isLoading = false
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
        scale = nextScale
        offset = if (nextScale > 1.01f) {
            offset + panChange
        } else {
            Offset.Zero
        }
    }

    val imageBackdrop = rememberLiquidBackdropState()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Image canvas with pinch-to-zoom, pan & double-tap zoom (captured into imageBackdrop)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .captureLiquidBackdrop(imageBackdrop)
        ) {
            val currentBmp = bitmap
            if (isLoading) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text("Loading image...", color = Color(0xB3FFFFFF), fontSize = 14.sp)
                }
            } else if (currentBmp == null || currentBmp.isRecycled) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text("Unable to load image.", color = Color(0xB3FFFFFF), fontSize = 14.sp)
                }
            } else {
                Image(
                    bitmap = currentBmp.asImageBitmap(),
                    contentDescription = item.displayName(p.showFileExtensions),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(item.fullRelativePath) {
                            detectTapGestures(
                                onDoubleTap = {
                                    if (scale > 1.05f) {
                                        scale = 1f
                                        offset = Offset.Zero
                                    } else {
                                        scale = 2.5f
                                    }
                                }
                            )
                        }
                        .transformable(state = transformState)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }
        }

        // Two real-time liquid glass overlays: (1) Back button, (2) File name
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // 1. Back button liquid glass overlay
            DarkViewerLiquidGlassSurface(
                shape = CircleShape,
                backdrop = imageBackdrop,
                blurDp = 6f,
                tintTop = Color(0x460D121E),
                tintBottom = Color(0x66080B12),
                modifier = Modifier
                    .size(46.dp)
                    .clickable { vm.popOverlay() }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = BrokenIcons.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // 2. File name liquid glass overlay
            DarkViewerLiquidGlassSurface(
                shape = RoundedCornerShape(23.dp),
                backdrop = imageBackdrop,
                blurDp = 6f,
                tintTop = Color(0x460D121E),
                tintBottom = Color(0x66080B12),
                modifier = Modifier
                    .weight(1f, fill = false)
                    .height(46.dp)
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp)
                ) {
                    Text(
                        text = item.displayName(p.showFileExtensions),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun AppFontBottomSheet(
    currentFont: AppFont,
    customFontPath: String?,
    customFontName: String?,
    onSelectBuiltIn: (AppFont) -> Unit,
    onSelectCustom: () -> Unit,
    onImportTtf: () -> Unit,
    onRemoveCustom: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val builtInFonts = remember { AppFont.entries.filter { it != AppFont.Custom } }
    val hasCustomFont = !customFontPath.isNullOrEmpty()
    val customFamily = remember(customFontPath) {
        if (hasCustomFont) resolveAppFontFamily(AppFont.Custom, customFontPath) else null
    }

    FrostedGlassBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = "App font",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = p.ink
            )
            Text(
                text = "Applies across Glimpse (Music Player keeps Poppins).",
                fontSize = 12.sp,
                color = p.muted,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            builtInFonts.forEach { font ->
                val selected = currentFont == font
                val previewFamily = remember(font) { builtInFontFamily(font) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (selected) p.accentSoft else Color(0x1C808080))
                        .border(
                            width = if (selected) 1.2.dp else 1.dp,
                            color = if (selected) p.accent else p.cardBorder,
                            shape = RoundedCornerShape(15.dp)
                        )
                        .clickable { onSelectBuiltIn(font) }
                        .padding(horizontal = 14.dp, vertical = 13.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = font.label,
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            fontFamily = previewFamily,
                            color = if (selected) p.accent else p.ink
                        )
                        Text(
                            text = "The quick brown fox · 128 GB",
                            fontSize = 12.sp,
                            fontFamily = previewFamily,
                            color = p.muted
                        )
                    }
                    if (selected) {
                        Icon(
                            imageVector = BrokenIcons.Check,
                            contentDescription = "Selected",
                            tint = p.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            if (hasCustomFont && customFamily != null) {
                val selected = currentFont == AppFont.Custom
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (selected) p.accentSoft else Color(0x1C808080))
                        .border(
                            width = if (selected) 1.2.dp else 1.dp,
                            color = if (selected) p.accent else p.cardBorder,
                            shape = RoundedCornerShape(15.dp)
                        )
                        .clickable(onClick = onSelectCustom)
                        .padding(horizontal = 14.dp, vertical = 13.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = customFontName ?: "Custom font",
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            fontFamily = customFamily,
                            color = if (selected) p.accent else p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Imported .ttf · 128 GB",
                            fontSize = 12.sp,
                            fontFamily = customFamily,
                            color = p.muted
                        )
                    }
                    if (selected) {
                        Icon(
                            imageVector = BrokenIcons.Check,
                            contentDescription = "Selected",
                            tint = p.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Color(0x24E5484D))
                            .clickable(onClick = onRemoveCustom)
                    ) {
                        Icon(
                            imageVector = BrokenIcons.Close,
                            contentDescription = "Remove custom font",
                            tint = Color(0xFFE5484D),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(2.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(15.dp))
                    .background(p.accentSoft)
                    .border(1.dp, p.accent, RoundedCornerShape(15.dp))
                    .clickable(onClick = onImportTtf)
                    .padding(vertical = 13.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = BrokenIcons.Add,
                        contentDescription = null,
                        tint = p.accent,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (hasCustomFont) "Replace .ttf font" else "Import .ttf font",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accent
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
