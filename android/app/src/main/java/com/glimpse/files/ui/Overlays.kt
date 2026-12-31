package com.glimpse.files.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.material3.Slider
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import com.glimpse.files.data.AppFont
import com.glimpse.files.data.AppIconVariant
import com.glimpse.files.data.AppLanguage
import com.glimpse.files.data.AppStrings
import com.glimpse.files.data.AppUpdateManager
import com.glimpse.files.data.CornerStyle
import com.glimpse.files.data.ExitBehavior
import com.glimpse.files.data.FileCategory
import com.glimpse.files.data.FileItem
import com.glimpse.files.data.ROOT_PATH_SENTINEL
import com.glimpse.files.data.RomanizeMode
import com.glimpse.files.data.ShizukuConnectionState
import com.glimpse.files.data.StorageSlice
import com.glimpse.files.data.ThemeMode
import com.glimpse.files.data.WallpaperStyle
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.TextButton
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.zIndex
import com.glimpse.files.data.AppSettings
import com.glimpse.files.data.VideoOverlayButton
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
    headerTrailing: (@Composable RowScope.() -> Unit)? = null,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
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
                    contentDescription = str.cancelSelectionDesc,
                    size = 40.dp,
                    onClick = { vm.clearSelection() }
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = str.selectedCount(vm.selectedKeys.size),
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
                        Text(str.selectAll, fontWeight = FontWeight.SemiBold, color = p.accent)
                    }
                }
            } else {
                GlassCircleButton(
                    icon = BrokenIcons.ArrowBack,
                    contentDescription = str.back,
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
                if (headerTrailing != null) {
                    Spacer(Modifier.width(8.dp))
                    headerTrailing()
                }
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
    val str = LocalAppStrings.current
    val isSelecting = vm.selectedKeys.isNotEmpty()
    val itemsList = vm.itemsForCategory(category)
    val currentSort = vm.sortForCategory(category)
    val isLoading = vm.isCategoryLoading(category)

    OverlayShell(
        title = str.categoryLabel(category),
        vm = vm,
        isSelecting = isSelecting,
        onSelectAll = { vm.selectAll(itemsList) },
        headerTrailing = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (itemsList.isNotEmpty() || !isLoading) {
                    GlassCard(
                        shape = CircleShape,
                        highDetailDispersion = false,
                        modifier = Modifier.height(36.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .padding(horizontal = 13.dp)
                                .fillMaxHeight()
                        ) {
                            Text(
                                text = "${itemsList.size}",
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.ink
                            )
                        }
                    }
                }
                UnifiedViewSortButton(
                    currentSort = currentSort,
                    isGridView = if (category == FileCategory.Images) true else vm.settings.isGridView,
                    onSelectSort = { vm.changeCategorySort(category, it) },
                    onToggleView = { vm.toggleViewMode() },
                    showViewToggle = category != FileCategory.Images,
                    wrapInGlass = true
                )
            }
        },
        onBack = { vm.popOverlay() }
    ) {
        val isImagesCategory = category == FileCategory.Images
        Column(modifier = Modifier.fillMaxSize()) {

            if (isLoading && itemsList.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text(str.loading, color = p.muted)
                }
            } else if (itemsList.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text(str.nothingHereYet, color = p.muted)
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
    val str = LocalAppStrings.current
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        try { focusRequester.requestFocus() } catch (_: Exception) {}
    }

    val matchingCategories = remember(vm.searchQuery, str) {
        val q = vm.searchQuery.trim().lowercase()
        if (q.isEmpty()) emptyList()
        else FileCategory.entries.filter {
            it != FileCategory.Recent &&
                (str.categoryLabel(it).lowercase().contains(q) || it.label.lowercase().contains(q))
        }
    }

    OverlayShell(
        title = str.tabSearch,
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
                        placeholder = { Text(str.searchPlaceholder, color = p.muted) },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(focusRequester)
                    )
                    if (vm.searchQuery.isNotEmpty()) {
                        IconButton(onClick = { vm.onSearchQueryChange("") }) {
                            Icon(BrokenIcons.Close, contentDescription = str.clear, tint = p.muted)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (vm.searchQuery.trim().isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text(
                        str.searchEmptyPrompt,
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
                                            Text(str.categoryLabel(cat), fontWeight = FontWeight.SemiBold, color = p.ink)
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
                                Text(str.searchNoMatches, color = p.muted)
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

private data class StorageSliceUiMeta(
    val icon: ImageVector,
    val subtitle: String?,
    val isExternalSettings: Boolean,
    val onOpen: () -> Unit
)

private fun launchAndroidSettings(
    ctx: Context,
    vm: GlimpseViewModel,
    primaryAction: String,
    fallbackAction: String,
    unavailableMessage: String
) {
    for (action in listOf(primaryAction, fallbackAction)) {
        try {
            ctx.startActivity(Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
            return
        } catch (_: Exception) {}
    }
    vm.showToast(unavailableMessage)
}

private fun resolveStorageSliceMeta(
    sliceName: String,
    vm: GlimpseViewModel,
    ctx: Context,
    str: AppStrings
): StorageSliceUiMeta = when (sliceName) {
    "Apps" -> StorageSliceUiMeta(
        icon = BrokenIcons.Android,
        subtitle = vm.storageInfo?.let { st ->
            if (st.hasRestrictedStorageAccess && st.appCacheBytes > 0L) {
                str.appsWithCacheSub(formatBytes(st.appCacheBytes))
            } else {
                str.appManagerTitle
            }
        } ?: str.appManagerTitle,
        isExternalSettings = false,
        onOpen = {
            vm.openOverlay(OverlayScreen.AppManager)
        }
    )
    "Images" -> StorageSliceUiMeta(
        icon = BrokenIcons.Image,
        subtitle = null,
        isExternalSettings = false,
        onOpen = { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.Images)) }
    )
    "Videos" -> StorageSliceUiMeta(
        icon = BrokenIcons.VideoFile,
        subtitle = null,
        isExternalSettings = false,
        onOpen = { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.Videos)) }
    )
    "Audio" -> StorageSliceUiMeta(
        icon = BrokenIcons.AudioFile,
        subtitle = null,
        isExternalSettings = false,
        onOpen = { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.Audio)) }
    )
    "Archives" -> StorageSliceUiMeta(
        icon = BrokenIcons.Archive,
        subtitle = null,
        isExternalSettings = false,
        onOpen = { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.Archives)) }
    )
    "Documents" -> StorageSliceUiMeta(
        icon = BrokenIcons.Description,
        subtitle = null,
        isExternalSettings = false,
        onOpen = { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.Documents)) }
    )
    "Other" -> StorageSliceUiMeta(
        icon = BrokenIcons.Folder,
        subtitle = str.browseRootSub,
        isExternalSettings = false,
        onOpen = { vm.openPinnedFolder(emptyList()) }
    )
    "System" -> StorageSliceUiMeta(
        icon = BrokenIcons.Build,
        subtitle = str.androidStorageSettingsSub,
        isExternalSettings = true,
        onOpen = {
            launchAndroidSettings(
                ctx = ctx,
                vm = vm,
                primaryAction = Settings.ACTION_INTERNAL_STORAGE_SETTINGS,
                fallbackAction = Settings.ACTION_SETTINGS,
                unavailableMessage = str.toastSettingsUnavailable
            )
        }
    )
    else -> StorageSliceUiMeta(
        icon = BrokenIcons.Folder,
        subtitle = str.browseRootSub,
        isExternalSettings = false,
        onOpen = { vm.openPinnedFolder(emptyList()) }
    )
}

private fun formatSharePercent(bytes: Long, total: Long): String {
    if (bytes <= 0L || total <= 0L) return "0"
    val pct = (bytes.toDouble() / total.toDouble()) * 100.0
    return if (pct < 1.0) "<1" else pct.roundToInt().toString()
}

@Composable
fun StorageAnalyticsOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val ctx = LocalContext.current
    val info = vm.storageInfo
    val insights = vm.storageInsights

    val usedBytes = info?.usedBytes ?: 0L
    val totalBytes = (info?.totalBytes ?: 1L).coerceAtLeast(1L)
    val freeBytes = info?.freeBytes ?: 0L
    val usedPctInt = ((usedBytes.toDouble() / totalBytes.toDouble()) * 100.0).roundToInt().coerceIn(0, 100)
    val freePctInt = (100 - usedPctInt).coerceIn(0, 100)

    val orderedSlices = remember(info) {
        info?.slices?.sortedByDescending { it.bytes } ?: emptyList()
    }
    val donutSlices = remember(orderedSlices) {
        orderedSlices.filter { it.bytes > 0L }
    }
    val donutTotalBytes = remember(donutSlices) {
        donutSlices.sumOf { it.bytes }.coerceAtLeast(1L)
    }

    var selectedSliceName by remember(info) { mutableStateOf<String?>(null) }
    var showRestrictedGuideDialog by remember { mutableStateOf(false) }
    val activeSlice = remember(orderedSlices, selectedSliceName) {
        orderedSlices.firstOrNull { it.name == selectedSliceName }
    }
    val activeSliceMeta = activeSlice?.let { resolveStorageSliceMeta(it.name, vm, ctx, str) }

    LaunchedEffect(vm.hasUsageStatsAccess) {
        if (vm.hasUsageStatsAccess) {
            showRestrictedGuideDialog = false
        }
    }

    val sweepAnim = remember { Animatable(0f) }
    LaunchedEffect(orderedSlices.isNotEmpty(), orderedSlices.firstOrNull()?.bytes, vm.hasUsageStatsAccess) {
        if (orderedSlices.isNotEmpty()) {
            sweepAnim.snapTo(0f)
            sweepAnim.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessVeryLow
                )
            )
        }
    }
    val sweepProgress = sweepAnim.value

    val refreshSpin = remember { Animatable(0f) }
    LaunchedEffect(vm.isRefreshingStorage || vm.isLoadingStorageInsights || vm.isScanningStorageBreakdown || donutSlices.isEmpty()) {
        if (vm.isRefreshingStorage || vm.isLoadingStorageInsights || vm.isScanningStorageBreakdown || donutSlices.isEmpty()) {
            while (true) {
                refreshSpin.animateTo(
                    targetValue = refreshSpin.value + 360f,
                    animationSpec = tween(durationMillis = 760, easing = LinearEasing)
                )
            }
        } else {
            refreshSpin.snapTo(refreshSpin.value % 360f)
        }
    }

    OverlayShell(
        title = str.storageAnalytics,
        vm = vm,
        headerTrailing = {
            val refreshInteraction = remember { MutableInteractionSource() }
            GlassCard(
                shape = CircleShape,
                hasShadow = false,
                modifier = Modifier
                    .size(40.dp)
                    .springPress(refreshInteraction, 0.85f)
                    .clickable(
                        interactionSource = refreshInteraction,
                        indication = null,
                        enabled = !vm.isRefreshingStorage
                    ) { vm.refreshStorageValues() }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = BrokenIcons.Refresh,
                        contentDescription = str.refreshStorageDesc,
                        tint = p.ink,
                        modifier = Modifier
                            .size(19.dp)
                            .graphicsLayer { rotationZ = refreshSpin.value }
                    )
                }
            }
        },
        onBack = { vm.popOverlay() }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp)
        ) {
            // 1. Hero Capacity Card
            GlassCard(
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(p.accentSoft)
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.Storage,
                                    contentDescription = null,
                                    tint = p.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = str.internalStorage,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.ink
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x1F17B88A))
                                .border(1.dp, Color(0x5517B88A), CircleShape)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = str.freePct(freePctInt.toString()),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF17B88A)
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = formatBytes(usedBytes),
                                fontSize = 24.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = p.ink
                            )
                            Text(
                                text = "/ ${formatBytes(totalBytes)} ${str.usedSpaceLabel.lowercase()}",
                                fontSize = 12.sp,
                                color = p.muted
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = formatBytes(freeBytes),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFF17B88A)
                            )
                            Text(
                                text = str.freeSpaceLabel,
                                fontSize = 11.sp,
                                color = p.muted
                            )
                        }
                    }

                    // Segmented capacity bar matching donut colors
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(11.dp)
                            .clip(CircleShape)
                            .background(p.ink.copy(alpha = if (p.isDark) 0.10f else 0.08f))
                    ) {
                        if (donutSlices.isEmpty()) {
                            val fallbackFrac = (usedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fallbackFrac)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(p.accent.copy(alpha = 0.65f))
                            )
                        } else {
                            val animatedUsedFraction = ((usedBytes.toDouble() / totalBytes.toDouble()).toFloat() * sweepProgress)
                                .coerceIn(0f, 1f)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                donutSlices.forEach { slice ->
                                    val w = ((slice.bytes.toDouble() / donutTotalBytes.toDouble()).toFloat() * animatedUsedFraction)
                                        .coerceIn(0f, 1f)
                                    if (w > 0.004f) {
                                        val isDimmed = selectedSliceName != null && selectedSliceName != slice.name
                                        Box(
                                            modifier = Modifier
                                                .weight(w)
                                                .fillMaxHeight()
                                                .clip(CircleShape)
                                                .background(Color(slice.colorHex).copy(alpha = if (isDimmed) 0.35f else 1f))
                                        )
                                    }
                                }
                                val freeWeight = (1f - animatedUsedFraction).coerceAtLeast(0f)
                                if (freeWeight > 0.004f) {
                                    Spacer(Modifier.weight(freeWeight))
                                }
                            }
                        }
                    }
                }
            }

            // 2. Interactive Glowing Donut Card
            GlassCard(
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 18.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(238.dp * LocalGlimpseMetrics.current.scale)
                    ) {
                        val trackRingColor = p.ink.copy(alpha = if (p.isDark) 0.07f else 0.05f)
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(donutSlices, donutTotalBytes) {
                                    detectTapGestures { offset ->
                                        val cx = size.width / 2f
                                        val cy = size.height / 2f
                                        val dx = offset.x - cx
                                        val dy = offset.y - cy
                                        val dist = hypot(dx, dy)
                                        val outerR = minOf(size.width, size.height) / 2f
                                        val innerR = outerR * 0.44f
                                        if (dist in innerR..outerR && donutSlices.isNotEmpty()) {
                                            var angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat() + 90f
                                            if (angle < 0f) angle += 360f
                                            var acc = 0f
                                            for (slice in donutSlices) {
                                                val sweep = slice.bytes.toFloat() / donutTotalBytes.toFloat() * 360f
                                                if (angle in acc..(acc + sweep)) {
                                                    selectedSliceName = if (selectedSliceName == slice.name) null else slice.name
                                                    break
                                                }
                                                acc += sweep
                                            }
                                        } else if (dist < innerR && selectedSliceName != null) {
                                            selectedSliceName = null
                                        }
                                    }
                                }
                        ) {
                            val baseStroke = 25.dp.toPx()
                            val activeStroke = 32.dp.toPx()
                            val padBase = activeStroke / 2f + 10.dp.toPx()
                            val arcTopLeft = Offset(padBase, padBase)
                            val arcSize = Size(size.width - padBase * 2f, size.height - padBase * 2f)

                            drawArc(
                                color = trackRingColor,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = arcTopLeft,
                                size = arcSize,
                                style = Stroke(width = baseStroke, cap = StrokeCap.Round)
                            )

                            if (donutSlices.isEmpty()) {
                                drawArc(
                                    color = p.accent.copy(alpha = 0.85f),
                                    startAngle = refreshSpin.value - 90f,
                                    sweepAngle = 88f,
                                    useCenter = false,
                                    topLeft = arcTopLeft,
                                    size = arcSize,
                                    style = Stroke(width = baseStroke, cap = StrokeCap.Round)
                                )
                            }

                            var startAngle = -90f
                            donutSlices.forEach { slice ->
                                val rawSweep = (slice.bytes.toFloat() / donutTotalBytes.toFloat()) * 360f * sweepProgress
                                if (rawSweep > 0.25f) {
                                    val isPicked = selectedSliceName == slice.name
                                    val alpha = if (selectedSliceName == null || isPicked) 1f else 0.36f
                                    val strokeWidth = if (isPicked) activeStroke else baseStroke
                                    val gapDeg = if (donutSlices.size > 1 && rawSweep > 8f) 3.2f else if (donutSlices.size > 1) 1.0f else 0f
                                    val drawSweep = (rawSweep - gapDeg).coerceAtLeast(1.2f)
                                    val arcStart = startAngle + gapDeg / 2f
                                    val cap = if (drawSweep >= 10f) StrokeCap.Round else StrokeCap.Butt
                                    val c = Color(slice.colorHex)

                                    drawArc(
                                        color = c.copy(alpha = if (isPicked) 0.34f else 0.14f * alpha),
                                        startAngle = arcStart,
                                        sweepAngle = drawSweep,
                                        useCenter = false,
                                        topLeft = arcTopLeft,
                                        size = arcSize,
                                        style = Stroke(width = strokeWidth + (if (isPicked) 15.dp.toPx() else 8.dp.toPx()), cap = cap)
                                    )
                                    drawArc(
                                        color = c.copy(alpha = alpha),
                                        startAngle = arcStart,
                                        sweepAngle = drawSweep,
                                        useCenter = false,
                                        topLeft = arcTopLeft,
                                        size = arcSize,
                                        style = Stroke(width = strokeWidth, cap = cap)
                                    )
                                    if (isPicked) {
                                        drawArc(
                                            color = Color.White.copy(alpha = 0.34f),
                                            startAngle = arcStart,
                                            sweepAngle = drawSweep,
                                            useCenter = false,
                                            topLeft = arcTopLeft,
                                            size = arcSize,
                                            style = Stroke(width = 3.dp.toPx(), cap = cap)
                                        )
                                    }
                                }
                                startAngle += rawSweep
                            }
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                            modifier = Modifier.padding(horizontal = 24.dp)
                        ) {
                            if (activeSlice != null && activeSliceMeta != null) {
                                val sliceColor = Color(activeSlice.colorHex)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(sliceColor)
                                    )
                                    Text(
                                        text = str.storageSliceLabel(activeSlice.name),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = formatBytes(activeSlice.bytes),
                                    fontSize = 23.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = p.ink
                                )
                                Text(
                                    text = str.sharePct(formatSharePercent(activeSlice.bytes, totalBytes)),
                                    fontSize = 11.sp,
                                    color = p.muted
                                )
                                Spacer(Modifier.height(2.dp))
                                val openInteraction = remember { MutableInteractionSource() }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier
                                        .springPress(openInteraction, 0.90f)
                                        .clip(CircleShape)
                                        .background(sliceColor.copy(alpha = 0.18f))
                                        .border(1.dp, sliceColor.copy(alpha = 0.45f), CircleShape)
                                        .clickable(interactionSource = openInteraction, indication = null) {
                                            activeSliceMeta.onOpen()
                                        }
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = str.openLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = sliceColor
                                    )
                                    Icon(
                                        imageVector = if (activeSliceMeta.isExternalSettings) BrokenIcons.OpenInNew else BrokenIcons.ChevronRight,
                                        contentDescription = null,
                                        tint = sliceColor,
                                        modifier = Modifier.size(12.dp)
                                    )
                                }
                            } else {
                                Text(
                                    text = formatBytes(usedBytes),
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = p.ink
                                )
                                Text(
                                    text = str.totalUsedLabel,
                                    fontSize = 12.sp,
                                    color = p.muted
                                )
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .clip(CircleShape)
                                        .background(p.accentSoft)
                                        .padding(horizontal = 10.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = "$usedPctInt%",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.accent
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = str.tapToInspectHint,
                        fontSize = 11.sp,
                        color = p.muted,
                        textAlign = TextAlign.Center
                    )
                }
            }

            // 2b. Restricted Storage Calculation Chip (disappears once Usage Access is granted)
            androidx.compose.animation.AnimatedVisibility(
                visible = !vm.hasUsageStatsAccess
            ) {
                val restrictedInteraction = remember { MutableInteractionSource() }
                GlassCard(
                    shape = RoundedCornerShape(18.dp),
                    hasShadow = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .springPress(restrictedInteraction, 0.97f)
                        .clickable(interactionSource = restrictedInteraction, indication = null) {
                            showRestrictedGuideDialog = true
                        }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(p.accentSoft.copy(alpha = 0.42f))
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(p.accent.copy(alpha = 0.16f))
                                .border(1.dp, p.accent.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                        ) {
                            Icon(
                                imageVector = BrokenIcons.LockOpen,
                                contentDescription = null,
                                tint = p.accent,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = str.restrictedStorageChip,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.ink,
                            lineHeight = 16.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = BrokenIcons.ChevronRight,
                            contentDescription = null,
                            tint = p.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // 3. Actionable Category Breakdown
            AnalyticsSectionHeader(
                title = str.categoryBreakdown,
                badgeText = orderedSlices.size.toString()
            )

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                orderedSlices.forEach { slice ->
                    val meta = resolveStorageSliceMeta(slice.name, vm, ctx, str)
                    StorageCategoryRowCard(
                        slice = slice,
                        label = str.storageSliceLabel(slice.name),
                        meta = meta,
                        sharePercentText = formatSharePercent(slice.bytes, totalBytes),
                        progressFraction = ((slice.bytes.toFloat() / donutTotalBytes.toFloat()) * sweepProgress)
                            .coerceIn(0f, 1f),
                        selected = selectedSliceName == slice.name
                    )
                }
            }

            // 4. Quick Cleanup 2x2 Bento Grid
            AnalyticsSectionHeader(title = str.quickCleanup)

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    QuickCleanupTile(
                        title = str.catLargeFiles,
                        valueText = if (insights.largeFilesCount > 0) formatBytes(insights.largeFilesBytes) else str.cleanEmptyLabel,
                        subtitle = "${str.itemsCount(insights.largeFilesCount)} • ${formatLargeFileThreshold(vm.settings.largeFileMinMb)}+",
                        icon = BrokenIcons.Storage,
                        accentColor = Color(0xFFF0457F),
                        onClick = { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.LargeFiles)) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickCleanupTile(
                        title = str.catApks,
                        valueText = if (insights.apkCount > 0) formatBytes(insights.apkBytes) else str.cleanEmptyLabel,
                        subtitle = str.itemsCount(insights.apkCount),
                        icon = BrokenIcons.Android,
                        accentColor = Color(0xFF7B61FF),
                        onClick = { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.Apks)) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val binCount = insights.trashCount.coerceAtLeast(vm.trashItems.size)
                    QuickCleanupTile(
                        title = str.recycleBin,
                        valueText = if (binCount > 0) formatBytes(insights.trashBytes) else str.cleanEmptyLabel,
                        subtitle = str.itemsCount(binCount),
                        icon = BrokenIcons.Delete,
                        accentColor = Color(0xFFE8590C),
                        actionChipLabel = if (binCount > 0 && !vm.isTrashEmptying) str.emptyActionLabel else null,
                        onActionChipClick = { vm.emptyTrash() },
                        onClick = { vm.openOverlay(OverlayScreen.RecycleBin) },
                        modifier = Modifier.weight(1f)
                    )
                    QuickCleanupTile(
                        title = str.mediaCacheLabel,
                        valueText = if (vm.thumbCacheBytes > 0L) formatBytes(vm.thumbCacheBytes) else str.cleanEmptyLabel,
                        subtitle = if (vm.thumbCacheBytes > 0L) str.clearCache else str.cacheEmptyLimit,
                        icon = BrokenIcons.Image,
                        accentColor = Color(0xFF17B88A),
                        onClick = { vm.clearThumbnailCache() },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // 5. Top Heavy Files Preview Card
            AnalyticsSectionHeader(
                title = str.topHeavyFiles,
                trailingLabel = str.openLabel,
                onTrailingClick = { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.LargeFiles)) }
            )

            GlassCard(
                shape = RoundedCornerShape(22.dp),
                hasShadow = false,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (insights.topLargeFiles.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 22.dp, horizontal = 16.dp)
                    ) {
                        Text(
                            text = str.noHeavyFilesYet,
                            fontSize = 13.sp,
                            color = p.muted
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        insights.topLargeFiles.forEachIndexed { idx, file ->
                            HeavyFilePreviewRow(
                                item = file,
                                vm = vm,
                                locationFallback = str.internalShort,
                                onOpen = { vm.openOrToggle(file, insights.topLargeFiles) },
                                onDelete = { vm.requestDeleteItems(listOf(file)) }
                            )
                            if (idx < insights.topLargeFiles.lastIndex) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp)
                                        .height(1.dp)
                                        .background(p.cardBorder.copy(alpha = 0.45f))
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showRestrictedGuideDialog) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showRestrictedGuideDialog = false },
                containerColor = p.overlayBg,
                modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
                titleContentColor = p.ink,
                textContentColor = p.ink,
                title = {
                    Text(
                        text = str.restrictedStorageDialogTitle,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink
                    )
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = str.restrictedStorageDialogBody,
                            fontSize = 13.sp,
                            color = p.muted,
                            lineHeight = 18.sp
                        )
                        val step1Interaction = remember { MutableInteractionSource() }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .springPress(step1Interaction, 0.96f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.accentSoft)
                                .border(1.dp, p.accent.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                                .clickable(interactionSource = step1Interaction, indication = null) {
                                    try {
                                        ctx.startActivity(
                                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                data = Uri.parse("package:${ctx.packageName}")
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                    } catch (_: Exception) {
                                        launchAndroidSettings(
                                            ctx = ctx,
                                            vm = vm,
                                            primaryAction = Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS,
                                            fallbackAction = Settings.ACTION_APPLICATION_SETTINGS,
                                            unavailableMessage = str.toastSettingsUnavailable
                                        )
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 11.dp)
                        ) {
                            Icon(
                                imageVector = BrokenIcons.Settings,
                                contentDescription = null,
                                tint = p.accent,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = str.restrictedStep1Btn,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.ink,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = BrokenIcons.OpenInNew,
                                contentDescription = null,
                                tint = p.accent,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        val step2Interaction = remember { MutableInteractionSource() }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .springPress(step2Interaction, 0.96f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(p.accent)
                                .clickable(interactionSource = step2Interaction, indication = null) {
                                    var launched = false
                                    try {
                                        ctx.startActivity(
                                            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                                                data = Uri.parse("package:${ctx.packageName}")
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        )
                                        launched = true
                                    } catch (_: Exception) {}
                                    if (!launched) {
                                        launchAndroidSettings(
                                            ctx = ctx,
                                            vm = vm,
                                            primaryAction = Settings.ACTION_USAGE_ACCESS_SETTINGS,
                                            fallbackAction = Settings.ACTION_SECURITY_SETTINGS,
                                            unavailableMessage = str.toastSettingsUnavailable
                                        )
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 11.dp)
                        ) {
                            Icon(
                                imageVector = BrokenIcons.LockOpen,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = str.restrictedStep2Btn,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = BrokenIcons.OpenInNew,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { showRestrictedGuideDialog = false }) {
                        Text(str.close, color = p.muted, fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }
    }
}

@Composable
private fun AnalyticsSectionHeader(
    title: String,
    badgeText: String? = null,
    trailingLabel: String? = null,
    onTrailingClick: (() -> Unit)? = null
) {
    val p = LocalGlimpsePalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 2.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = p.ink
            )
            if (badgeText != null) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(p.accentSoft)
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accent
                    )
                }
            }
        }
        if (trailingLabel != null && onTrailingClick != null) {
            val actionInteraction = remember { MutableInteractionSource() }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .springPress(actionInteraction, 0.90f)
                    .clip(CircleShape)
                    .background(p.accentSoft)
                    .clickable(interactionSource = actionInteraction, indication = null, onClick = onTrailingClick)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = trailingLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.accent
                )
                Icon(
                    imageVector = BrokenIcons.ChevronRight,
                    contentDescription = null,
                    tint = p.accent,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
private fun StorageCategoryRowCard(
    slice: StorageSlice,
    label: String,
    meta: StorageSliceUiMeta,
    sharePercentText: String,
    progressFraction: Float,
    selected: Boolean
) {
    val p = LocalGlimpsePalette.current
    val sliceColor = Color(slice.colorHex)
    val interaction = remember { MutableInteractionSource() }
    GlassCard(
        shape = RoundedCornerShape(20.dp),
        selected = selected,
        hasShadow = false,
        modifier = Modifier
            .fillMaxWidth()
            .springPress(interaction, 0.97f)
            .clickable(interactionSource = interaction, indication = null) { meta.onOpen() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(sliceColor.copy(alpha = 0.16f))
                    .border(1.dp, sliceColor.copy(alpha = 0.35f), RoundedCornerShape(13.dp))
            ) {
                Icon(
                    imageVector = meta.icon,
                    contentDescription = null,
                    tint = sliceColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = label,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (meta.subtitle != null) {
                            Text(
                                text = meta.subtitle,
                                fontSize = 11.sp,
                                color = p.muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = formatBytes(slice.bytes),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.ink
                        )
                        Text(
                            text = "$sharePercentText%",
                            fontSize = 11.sp,
                            color = p.muted
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(p.ink.copy(alpha = if (p.isDark) 0.10f else 0.08f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(fraction = progressFraction.coerceIn(0f, 1f))
                            .clip(CircleShape)
                            .background(sliceColor)
                    )
                }
            }

            Icon(
                imageVector = if (meta.isExternalSettings) BrokenIcons.OpenInNew else BrokenIcons.ChevronRight,
                contentDescription = null,
                tint = p.muted,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun QuickCleanupTile(
    title: String,
    valueText: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    actionChipLabel: String? = null,
    onActionChipClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val interaction = remember { MutableInteractionSource() }
    GlassCard(
        shape = RoundedCornerShape(20.dp),
        hasShadow = false,
        modifier = modifier
            .springPress(interaction, 0.95f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(11.dp))
                        .background(accentColor.copy(alpha = 0.16f))
                        .border(1.dp, accentColor.copy(alpha = 0.34f), RoundedCornerShape(11.dp))
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (actionChipLabel != null && onActionChipClick != null) {
                    val chipInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .springPress(chipInteraction, 0.88f)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.18f))
                            .border(1.dp, accentColor.copy(alpha = 0.45f), CircleShape)
                            .clickable(interactionSource = chipInteraction, indication = null, onClick = onActionChipClick)
                            .padding(horizontal = 9.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = actionChipLabel,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = valueText,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    fontSize = 11.sp,
                    color = p.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun HeavyFilePreviewRow(
    item: FileItem,
    vm: GlimpseViewModel,
    locationFallback: String,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val rowInteraction = remember { MutableInteractionSource() }
    val delInteraction = remember { MutableInteractionSource() }
    val locationLabel = item.pathSegments.joinToString("/").ifEmpty { locationFallback }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .springPress(rowInteraction, 0.98f)
            .clickable(interactionSource = rowInteraction, indication = null, onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 11.dp)
    ) {
        FileThumbnailBadge(
            item = item,
            vm = vm,
            modifier = Modifier.size(40.dp),
            cornerRadius = 11.dp,
            iconSize = 20.dp
        )
        Column(
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = item.name,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${formatBytes(item.size)} • $locationLabel",
                fontSize = 11.sp,
                color = p.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .springPress(delInteraction, 0.85f)
                .clip(CircleShape)
                .background(Color(0x1AE5484D))
                .border(1.dp, Color(0x40E5484D), CircleShape)
                .clickable(interactionSource = delInteraction, indication = null, onClick = onDelete)
        ) {
            Icon(
                imageVector = BrokenIcons.Delete,
                contentDescription = null,
                tint = Color(0xFFE5484D),
                modifier = Modifier.size(16.dp)
            )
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
    val str = LocalAppStrings.current
    val binCount = vm.trashItems.size
    val tools = listOf(
        ToolTileSpec(
            str.recycleBin,
            str.itemsCount(binCount),
            BrokenIcons.Delete,
            Color(0xFFE8590C)
        ) { vm.openOverlay(OverlayScreen.RecycleBin) },
        ToolTileSpec(
            str.ftpServer,
            if (vm.ftpRunning) str.runningLabel else str.stoppedLabel,
            BrokenIcons.Wifi,
            Color(0xFF17B88A)
        ) { vm.openOverlay(OverlayScreen.FtpServer) },
        ToolTileSpec(
            str.webShareShort,
            if (vm.webShareRunning) str.runningLabel else str.stoppedLabel,
            BrokenIcons.Lock,
            Color(0xFF0EA5E9)
        ) { vm.openOverlay(OverlayScreen.WebShare) },
        ToolTileSpec(
            str.catArchives,
            str.toolArchivesSub,
            BrokenIcons.Archive,
            Color(0xFFE8960F)
        ) { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.Archives)) },
        ToolTileSpec(
            str.toolCompressTitle,
            str.toolCompressSub,
            BrokenIcons.Folder,
            Color(0xFF7B61FF)
        ) { vm.zipDialogTarget = vm.currentPath to emptyList() },
        ToolTileSpec(
            str.catLargeFiles,
            str.toolLargeFilesSub(formatLargeFileThreshold(vm.settings.largeFileMinMb)),
            BrokenIcons.Storage,
            Color(0xFFF0457F)
        ) { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.LargeFiles)) },
        ToolTileSpec(
            str.catThisWeek,
            str.toolThisWeekSub,
            BrokenIcons.Schedule,
            Color(0xFF2A8CF0)
        ) { vm.openOverlay(OverlayScreen.CategoryList(FileCategory.ThisWeek)) }
    )

    OverlayShell(title = str.tabMore, vm = vm, onBack = { vm.popOverlay() }) {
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
                    hasShadow = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .springPress(interaction, 0.92f)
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
    val str = LocalAppStrings.current
    OverlayShell(title = str.recycleBin, vm = vm, onBack = { vm.popOverlay() }) {
        Column(modifier = Modifier.fillMaxSize()) {
            Text(
                text = str.recycleRetention(vm.settings.binRetentionDays),
                fontSize = 13.sp,
                color = p.muted
            )
            Spacer(Modifier.height(12.dp))

            if (vm.isTrashEmptying) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text(str.emptyingRecycleBin, color = p.muted)
                }
            } else if (vm.trashItems.isEmpty()) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Text(
                        str.recycleBinEmpty,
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
                                        text = "${formatBytes(item.size)}, ${str.deletedAgo(str.relativeTime(item.deletedAtMs))}",
                                        fontSize = 12.sp,
                                        color = p.muted
                                    )
                                }
                                GlassCircleButton(
                                    icon = BrokenIcons.Restore,
                                    contentDescription = str.restoreAction,
                                    size = 38.dp,
                                    onClick = { vm.restoreTrashItem(item) }
                                )
                                GlassCircleButton(
                                    icon = BrokenIcons.Close,
                                    contentDescription = str.deleteForever,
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
                                Text(str.emptyRecycleBin, fontWeight = FontWeight.Bold, color = p.ink)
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
    val str = LocalAppStrings.current
    OverlayShell(title = str.ftpServer, vm = vm, onBack = { vm.popOverlay() }) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
            GlassCard(shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(16.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(str.wirelessTransfer, fontWeight = FontWeight.Bold, color = p.ink)
                        Text(
                            text = if (vm.ftpRunning) str.ftpRunningDesc else str.ftpStoppedDesc,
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
                            str.ftpCreds(vm.settings.ftpUser, vm.settings.ftpPass),
                            fontSize = 13.sp,
                            color = p.muted
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            str.ftpWifiHint,
                            fontSize = 12.sp,
                            color = p.muted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(top = 36.dp)) {
                    Text(
                        str.ftpDisabledHint,
                        color = p.muted,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

private fun copyToClipboard(ctx: Context, label: String, text: String) {
    try {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    } catch (_: Exception) {}
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WebShareOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val ctx = LocalContext.current
    val s = vm.settings
    val stats = vm.webShareStats
    val scheme = if (s.webShareHttps) "https" else "http"
    val shareUrl = "$scheme://${vm.webShareIp}:${s.webSharePort}"

    var portText by remember(s.webSharePort) { mutableStateOf(s.webSharePort.toString()) }
    var pinText by remember(s.webSharePin) { mutableStateOf(s.webSharePin) }
    val parsedPort = portText.toIntOrNull()
    val portValid = parsedPort != null && parsedPort in 1024..65535
    val portDirty = portValid && parsedPort != s.webSharePort
    val cleanPin = pinText.trim()
    val pinDirty = cleanPin.length >= 4 && cleanPin != s.webSharePin

    OverlayShell(
        title = str.webShare,
        vm = vm,
        headerTrailing = {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (s.webShareHttps) Color(0x2417B88A) else Color(0x24E8960F)
                    )
                    .border(
                        1.dp,
                        if (s.webShareHttps) Color(0x6617B88A) else Color(0x66E8960F),
                        CircleShape
                    )
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = if (s.webShareHttps) "HTTPS" else "HTTP",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (s.webShareHttps) Color(0xFF17B88A) else Color(0xFFE8960F)
                )
            }
        },
        onBack = { vm.popOverlay() }
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp)
        ) {
            // 1. Hero Server Control & URL Card
            GlassCard(shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.padding(18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        val badgeColor = if (vm.webShareRunning) Color(0xFF17B88A) else Color(0xFF0EA5E9)
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(badgeColor.copy(alpha = 0.16f))
                                .border(1.dp, badgeColor.copy(alpha = 0.40f), RoundedCornerShape(14.dp))
                        ) {
                            Icon(
                                imageVector = if (s.webShareHttps) BrokenIcons.Lock else BrokenIcons.Wifi,
                                contentDescription = null,
                                tint = badgeColor,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = str.webShareServerTitle,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.ink
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (vm.webShareRunning) Color(0xFF17B88A) else p.muted.copy(alpha = 0.55f))
                                )
                                Text(
                                    text = if (vm.webShareRunning) str.webShareRunningDesc else str.webShareStoppedDesc,
                                    fontSize = 12.sp,
                                    color = p.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Switch(
                            checked = vm.webShareRunning,
                            enabled = !vm.webShareStarting,
                            onCheckedChange = { vm.toggleWebShareServer(it) }
                        )
                    }

                    if (vm.webShareRunning) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(p.accentSoft)
                                .border(1.dp, p.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Text(
                                text = shareUrl,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = p.ink,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = str.webShareWifiHint,
                                fontSize = 11.5.sp,
                                color = p.muted,
                                textAlign = TextAlign.Center
                            )
                            if (s.webShareRequirePin) {
                                Box(
                                    modifier = Modifier
                                        .padding(top = 2.dp)
                                        .clip(CircleShape)
                                        .background(p.cardFill)
                                        .border(1.dp, p.cardBorder, CircleShape)
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = "${str.webSharePinLabel}: ${s.webSharePin}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.accent
                                    )
                                }
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            WebShareActionPill(
                                label = str.webShareCopyUrl,
                                icon = BrokenIcons.ContentCopy,
                                accentColor = p.accent,
                                onClick = {
                                    copyToClipboard(ctx, "Glimpse Web Share", shareUrl)
                                    vm.showToast(str.toastWebShareCopied)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            WebShareActionPill(
                                label = str.webShareShareUrl,
                                icon = BrokenIcons.Share,
                                accentColor = Color(0xFF7B61FF),
                                onClick = {
                                    val body = if (s.webShareRequirePin) {
                                        "$shareUrl\n${str.webSharePinLabel}: ${s.webSharePin}"
                                    } else {
                                        shareUrl
                                    }
                                    try {
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "text/plain"
                                            putExtra(Intent.EXTRA_TEXT, body)
                                        }
                                        ctx.startActivity(
                                            Intent.createChooser(shareIntent, str.webShare)
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    } catch (_: Exception) {}
                                },
                                modifier = Modifier.weight(1f)
                            )
                            WebShareActionPill(
                                label = str.webShareOpenBrowser,
                                icon = BrokenIcons.OpenInNew,
                                accentColor = Color(0xFF17B88A),
                                onClick = {
                                    try {
                                        ctx.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse(shareUrl))
                                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        )
                                    } catch (_: Exception) {}
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (s.webShareHttps && stats.certFingerprint.isNotEmpty()) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x16808080))
                                    .padding(horizontal = 12.dp, vertical = 9.dp)
                            ) {
                                Text(
                                    text = "TLS SHA-256 · ${stats.certFingerprint}...",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.ink
                                )
                                Text(
                                    text = str.webShareSelfSignedNote,
                                    fontSize = 11.sp,
                                    color = p.muted
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0x16808080))
                                .padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = str.webShareDisabledHint,
                                fontSize = 12.sp,
                                color = p.muted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            // 2. Shared Folder Scope Selector
            GlassCard(shape = RoundedCornerShape(22.dp), hasShadow = false, modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
                    Text(str.webShareFolderLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
                    val curFolderRel = if (vm.currentPath.isNotEmpty() && vm.currentPath.firstOrNull() != ROOT_PATH_SENTINEL) {
                        vm.currentPath.joinToString("/")
                    } else {
                        null
                    }
                    val scopeOptions = mutableListOf(
                        "" to str.internalShort,
                        "Download" to "Download",
                        "DCIM" to "DCIM",
                        "Documents" to "Documents",
                        "Pictures" to "Pictures"
                    )
                    if (curFolderRel != null && scopeOptions.none { it.first == curFolderRel }) {
                        scopeOptions.add(curFolderRel to "${str.webShareCurrentFolder}: ${vm.currentPath.last()}")
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        scopeOptions.forEach { (rel, label) ->
                            val picked = s.webShareRootRelPath == rel
                            val chipInt = remember(rel) { MutableInteractionSource() }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier
                                    .springPress(chipInt, 0.90f)
                                    .clip(CircleShape)
                                    .background(if (picked) p.accentSoft else Color(0x1E808080))
                                    .border(1.dp, if (picked) p.accent else p.cardBorder, CircleShape)
                                    .clickable(interactionSource = chipInt, indication = null) {
                                        vm.updateWebShareSettings(s.copy(webShareRootRelPath = rel))
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp)
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.Folder,
                                    contentDescription = null,
                                    tint = if (picked) p.accent else p.muted,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (picked) FontWeight.Bold else FontWeight.Medium,
                                    color = if (picked) p.accent else p.ink
                                )
                            }
                        }
                    }
                }
            }

            // 3. Security, Protocol & Access Controls
            GlassCard(shape = RoundedCornerShape(22.dp), hasShadow = false, modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                    Text(str.secPowerToolsTitle, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)

                    SwitchOptionRow(
                        title = str.webShareHttpsTitle,
                        subtitle = str.webShareHttpsSub,
                        checked = s.webShareHttps,
                        onCheckedChange = { vm.updateWebShareSettings(s.copy(webShareHttps = it)) }
                    )

                    SwitchOptionRow(
                        title = str.webShareRequirePinTitle,
                        subtitle = str.webShareRequirePinSub,
                        checked = s.webShareRequirePin,
                        onCheckedChange = { vm.updateWebShareSettings(s.copy(webShareRequirePin = it)) }
                    )

                    if (s.webShareRequirePin) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedTextField(
                                value = pinText,
                                onValueChange = { v -> pinText = v.filter { !it.isWhitespace() }.take(12) },
                                label = { Text(str.webSharePinLabel) },
                                isError = cleanPin.isNotEmpty() && cleanPin.length < 4,
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            if (pinDirty) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(p.accentSoft)
                                        .border(1.dp, p.accent, RoundedCornerShape(12.dp))
                                        .clickable { vm.updateWebShareSettings(s.copy(webSharePin = cleanPin)) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Text(str.applyLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.accent)
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color(0x22808080))
                                    .border(1.dp, p.cardBorder, RoundedCornerShape(12.dp))
                                    .clickable { vm.regenerateWebSharePin() }
                                    .padding(horizontal = 11.dp, vertical = 10.dp)
                            ) {
                                Text(str.webShareNewPin, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                            }
                        }
                    }

                    SwitchOptionRow(
                        title = str.webShareAllowUploadTitle,
                        subtitle = str.webShareAllowUploadSub,
                        checked = s.webShareAllowUpload,
                        onCheckedChange = { vm.updateWebShareSettings(s.copy(webShareAllowUpload = it)) }
                    )

                    SwitchOptionRow(
                        title = str.webShareAllowDeleteTitle,
                        subtitle = str.webShareAllowDeleteSub,
                        checked = s.webShareAllowDelete,
                        onCheckedChange = { vm.updateWebShareSettings(s.copy(webShareAllowDelete = it)) }
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedTextField(
                            value = portText,
                            onValueChange = { v -> portText = v.filter { it.isDigit() }.take(5) },
                            label = { Text(str.webSharePortLabel) },
                            isError = portText.isNotEmpty() && !portValid,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        if (portDirty && parsedPort != null) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.accentSoft)
                                    .border(1.dp, p.accent, RoundedCornerShape(12.dp))
                                    .clickable { vm.updateWebShareSettings(s.copy(webSharePort = parsedPort)) }
                                    .padding(horizontal = 14.dp, vertical = 11.dp)
                            ) {
                                Text(str.applyLabel, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.accent)
                            }
                        }
                    }
                }
            }

            // 4. Live Transfer Telemetry & Activity
            GlassCard(shape = RoundedCornerShape(22.dp), hasShadow = false, modifier = Modifier.fillMaxWidth()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                    Text(str.webShareActivity, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        WebShareStatTile(str.webShareRequests, stats.requests.toString(), p.accent, Modifier.weight(1f))
                        WebShareStatTile(str.webShareDownloads, stats.downloads.toString(), Color(0xFF17B88A), Modifier.weight(1f))
                        WebShareStatTile(str.webShareUploads, stats.uploads.toString(), Color(0xFF7B61FF), Modifier.weight(1f))
                    }

                    if (stats.logs.isEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp)
                        ) {
                            Text(str.webShareNoActivity, fontSize = 12.sp, color = p.muted)
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            stats.logs.take(8).forEach { log ->
                                val tagColor = when (log.method) {
                                    "DL", "ZIP" -> Color(0xFF17B88A)
                                    "UP", "DIR" -> Color(0xFF7B61FF)
                                    "DEL" -> Color(0xFFE5484D)
                                    "AUTH" -> Color(0xFFE8960F)
                                    else -> p.accent
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0x16808080))
                                        .padding(horizontal = 10.dp, vertical = 7.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(tagColor.copy(alpha = 0.20f))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = log.method,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = tagColor
                                        )
                                    }
                                    Text(
                                        text = log.detail,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = p.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = log.timeLabel,
                                        fontSize = 10.5.sp,
                                        color = p.muted
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

    }
}

@Composable
private fun WebShareActionPill(
    label: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        modifier = modifier
            .springPress(interaction, 0.90f)
            .clip(RoundedCornerShape(14.dp))
            .background(accentColor.copy(alpha = 0.16f))
            .border(1.dp, accentColor.copy(alpha = 0.40f), RoundedCornerShape(14.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accentColor,
            modifier = Modifier.size(15.dp)
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun WebShareStatTile(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.10f))
            .border(1.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(14.dp))
            .padding(vertical = 10.dp, horizontal = 6.dp)
    ) {
        Text(text = value, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = p.ink)
        Text(text = label, fontSize = 11.sp, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                val optInteraction = remember(idx) { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .springPress(optInteraction, 0.89f)
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (active) p.cardFill else Color.Transparent)
                        .clickable(interactionSource = optInteraction, indication = null) { onSelect(idx) }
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

private val SubtitleTextColorPresets = listOf(
    0xFFFFFFFF.toInt(), // White (default)
    0xFFFFE57F.toInt(), // Soft Yellow
    0xFF80F0FF.toInt(), // Cyan
    0xFF86FF96.toInt(), // Mint Green
    0xFFF9A8C9.toInt(), // Soft Pink
    0xFFFFB74D.toInt()  // Soft Orange
)

private val SubtitleBgColorPresets = listOf(
    0xFF000000.toInt(), // Black (default)
    0xFF3F434A.toInt(), // Dark Gray
    0xFF1F2B47.toInt(), // Navy Blue
    0xFF422866.toInt(), // Deep Purple
    0xFF5E232D.toInt(), // Dark Maroon
    0xFFFFFFFF.toInt()  // White
)

private val SubtitleRainbowColors = listOf(
    Color(0xFFFF3B30),
    Color(0xFFFF9500),
    Color(0xFFFFCC00),
    Color(0xFF34C759),
    Color(0xFF00C7BE),
    Color(0xFF007AFF),
    Color(0xFFAF52DE),
    Color(0xFFFF2D55),
    Color(0xFFFF3B30)
)

@Composable
private fun SubtitleColorRow(
    title: String,
    subtitle: String,
    presets: List<Int>,
    selectedArgb: Int,
    customSaturation: Float,
    customValue: Float,
    titleColor: Color,
    subtitleColor: Color,
    accentColor: Color,
    onSelectColor: (Int) -> Unit
) {
    val str = LocalAppStrings.current
    val isCustomActive = selectedArgb !in presets
    var showHuePicker by remember { mutableStateOf(isCustomActive) }
    var customHue by remember {
        val hsv = FloatArray(3)
        android.graphics.Color.colorToHSV(selectedArgb, hsv)
        mutableFloatStateOf(if (isCustomActive) hsv[0] else 200f)
    }
    val customPreview = Color.hsv(customHue, customSaturation, customValue)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = titleColor
            )
            Text(
                text = subtitle,
                fontSize = 12.sp,
                color = subtitleColor
            )
        }

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            presets.forEach { argb ->
                val color = Color(argb)
                val selected = selectedArgb == argb
                val checkTint = if (color.luminance() > 0.5f) Color(0xFF111318) else Color.White
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .border(
                            width = if (selected) 2.dp else 0.dp,
                            color = if (selected) accentColor else Color.Transparent,
                            shape = CircleShape
                        )
                        .padding(if (selected) 3.dp else 0.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(
                            width = if (!selected) 1.dp else 0.dp,
                            color = if (!selected) Color.White.copy(alpha = 0.22f) else Color.Transparent,
                            shape = CircleShape
                        )
                        .clickable {
                            showHuePicker = false
                            onSelectColor(argb)
                        }
                ) {
                    if (selected) {
                        Icon(
                            imageVector = BrokenIcons.Check,
                            contentDescription = null,
                            tint = checkTint,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // 7th swatch: Custom hue circle (rainbow ring)
            val customSelected = isCustomActive
            val customCheckTint = if (customPreview.luminance() > 0.5f) Color(0xFF111318) else Color.White
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .border(
                        width = 2.dp,
                        brush = if (customSelected) Brush.linearGradient(listOf(accentColor, accentColor))
                        else Brush.sweepGradient(SubtitleRainbowColors),
                        shape = CircleShape
                    )
                    .padding(3.dp)
                    .clip(CircleShape)
                    .background(if (customSelected) customPreview else Color.Transparent)
                    .border(
                        width = if (!customSelected) 1.dp else 0.dp,
                        color = if (!customSelected) Color.White.copy(alpha = 0.14f) else Color.Transparent,
                        shape = CircleShape
                    )
                    .clickable {
                        showHuePicker = !showHuePicker || !customSelected
                        if (!customSelected) {
                            onSelectColor(Color.hsv(customHue, customSaturation, customValue).toArgb())
                        }
                    }
            ) {
                if (customSelected) {
                    Icon(
                        imageVector = BrokenIcons.Check,
                        contentDescription = str.subtitleCustomHue,
                        tint = customCheckTint,
                        modifier = Modifier.size(15.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Brush.sweepGradient(SubtitleRainbowColors))
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showHuePicker,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = str.subtitleCustomHue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = subtitleColor,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(customPreview)
                            .border(1.dp, Color.White.copy(alpha = 0.3f), CircleShape)
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(CircleShape)
                            .background(Brush.horizontalGradient(SubtitleRainbowColors))
                    )
                    Slider(
                        value = customHue,
                        onValueChange = { hue ->
                            customHue = hue
                            onSelectColor(Color.hsv(hue, customSaturation, customValue).toArgb())
                        },
                        valueRange = 0f..360f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color.Transparent,
                            inactiveTrackColor = Color.Transparent
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun SubtitleStyleSliderRow(
    title: String,
    subtitle: String,
    valueLabel: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    titleColor: Color,
    subtitleColor: Color,
    accentColor: Color,
    onValueChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor
                )
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = subtitleColor
                )
            }
            Text(
                text = valueLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = accentColor
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = accentColor.copy(alpha = 0.22f)
            )
        )
    }
}

@Composable
fun SubtitleStyleSettingsContent(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
    showLivePreview: Boolean = true,
    isDarkSurface: Boolean = false
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val titleColor = if (isDarkSurface) Color.White else p.ink
    val subtitleColor = if (isDarkSurface) Color(0xB8FFFFFF) else p.muted
    val dividerColor = if (isDarkSurface) Color(0x1FFFFFFF) else p.muted.copy(alpha = 0.16f)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (showLivePreview) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = str.subtitleLivePreview,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = titleColor
                    )
                    Text(
                        text = str.subtitleLivePreviewSub,
                        fontSize = 12.sp,
                        color = subtitleColor
                    )
                }
                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(154.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF3E588C),
                                    Color(0xFF232E4B),
                                    Color(0xFF141B2E)
                                )
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                ) {
                    val rawBottom = maxHeight * settings.subtitleVerticalPosition.coerceIn(0f, 0.40f)
                    val safeBottom = rawBottom.coerceIn(0.dp, (maxHeight - 52.dp).coerceAtLeast(0.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 12.dp, end = 12.dp, bottom = safeBottom + 6.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                Color(settings.subtitleBgColorArgb)
                                    .copy(alpha = settings.subtitleBgOpacity.coerceIn(0f, 1f))
                            )
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        val baseDensity = LocalBaseDensity.current ?: LocalDensity.current
                        CompositionLocalProvider(LocalDensity provides baseDensity) {
                            Text(
                                text = str.subtitleSampleText,
                                fontSize = settings.subtitleTextSizeSp.coerceIn(12f, 32f).sp,
                                fontWeight = FontWeight.Medium,
                                color = Color(settings.subtitleTextColorArgb),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = (settings.subtitleTextSizeSp.coerceIn(12f, 32f) * 1.25f).sp
                            )
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(dividerColor)
            )
        }

        SubtitleColorRow(
            title = str.subtitleTextColorTitle,
            subtitle = str.subtitleTextColorSub,
            presets = SubtitleTextColorPresets,
            selectedArgb = settings.subtitleTextColorArgb,
            customSaturation = 0.55f,
            customValue = 1.0f,
            titleColor = titleColor,
            subtitleColor = subtitleColor,
            accentColor = p.accent,
            onSelectColor = { onUpdate(settings.copy(subtitleTextColorArgb = it)) }
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor)
        )

        SubtitleColorRow(
            title = str.subtitleBgColorTitle,
            subtitle = str.subtitleBgColorSub,
            presets = SubtitleBgColorPresets,
            selectedArgb = settings.subtitleBgColorArgb,
            customSaturation = 0.60f,
            customValue = 0.36f,
            titleColor = titleColor,
            subtitleColor = subtitleColor,
            accentColor = p.accent,
            onSelectColor = { onUpdate(settings.copy(subtitleBgColorArgb = it)) }
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor)
        )

        SubtitleStyleSliderRow(
            title = str.subtitleBgOpacityTitle,
            subtitle = str.subtitleBgOpacitySub,
            valueLabel = "${(settings.subtitleBgOpacity.coerceIn(0f, 1f) * 100f).roundToInt()} %",
            value = settings.subtitleBgOpacity.coerceIn(0f, 1f),
            range = 0f..1f,
            titleColor = titleColor,
            subtitleColor = subtitleColor,
            accentColor = p.accent,
            onValueChange = { onUpdate(settings.copy(subtitleBgOpacity = it)) }
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor)
        )

        SubtitleStyleSliderRow(
            title = str.subtitleTextSizeTitle,
            subtitle = str.subtitleTextSizeSub,
            valueLabel = "${settings.subtitleTextSizeSp.coerceIn(12f, 32f).roundToInt()} sp",
            value = settings.subtitleTextSizeSp.coerceIn(12f, 32f),
            range = 12f..32f,
            titleColor = titleColor,
            subtitleColor = subtitleColor,
            accentColor = p.accent,
            onValueChange = { onUpdate(settings.copy(subtitleTextSizeSp = it)) }
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor)
        )

        SubtitleStyleSliderRow(
            title = str.subtitleVerticalPosTitle,
            subtitle = str.subtitleVerticalPosSub,
            valueLabel = "${(settings.subtitleVerticalPosition.coerceIn(0f, 0.40f) * 100f).roundToInt()} %",
            value = settings.subtitleVerticalPosition.coerceIn(0f, 0.40f),
            range = 0f..0.40f,
            titleColor = titleColor,
            subtitleColor = subtitleColor,
            accentColor = p.accent,
            onValueChange = { onUpdate(settings.copy(subtitleVerticalPosition = it)) }
        )
    }
}

private enum class SettingsSection(
    val icon: ImageVector,
    val accentColor: Color
) {
    Appearance(
        icon = BrokenIcons.Palette,
        accentColor = Color(0xFF38BDF8)
    ),
    Layout(
        icon = BrokenIcons.GridView,
        accentColor = Color(0xFF818CF8)
    ),
    Storage(
        icon = BrokenIcons.Storage,
        accentColor = Color(0xFF29D3A3)
    ),
    Behavior(
        icon = BrokenIcons.Tune,
        accentColor = Color(0xFFF472B6)
    ),
    AudioVideoPlayer(
        icon = BrokenIcons.PlayCircleOutline,
        accentColor = Color(0xFF60A5FA)
    ),
    PowerTools(
        icon = BrokenIcons.Build,
        accentColor = Color(0xFFFFB84D)
    ),
    AppAndDeveloper(
        icon = BrokenIcons.Info,
        accentColor = Color(0xFFB57BFF)
    );

    fun localizedTitle(str: AppStrings): String = when (this) {
        Appearance -> str.secAppearanceTitle
        Layout -> str.secLayoutTitle
        Storage -> str.secBehaviorTitle
        Behavior -> str.secSeparateBehaviorTitle
        AudioVideoPlayer -> str.secAudioVideoTitle
        PowerTools -> str.secPowerToolsTitle
        AppAndDeveloper -> str.secAppDevTitle
    }

    fun localizedSubtitle(str: AppStrings): String = when (this) {
        Appearance -> str.secAppearanceSub
        Layout -> str.secLayoutSub
        Storage -> str.secBehaviorSub
        Behavior -> str.secSeparateBehaviorSub
        AudioVideoPlayer -> str.secAudioVideoSub
        PowerTools -> str.secPowerToolsSub
        AppAndDeveloper -> str.secAppDevSub
    }
}

private fun videoOverlayButtonIcon(btn: VideoOverlayButton): ImageVector = when (btn) {
    VideoOverlayButton.Fullscreen -> BrokenIcons.Fullscreen
    VideoOverlayButton.Lock -> BrokenIcons.LockOpen
    VideoOverlayButton.Audio -> BrokenIcons.Audiotrack
    VideoOverlayButton.Subtitles -> BrokenIcons.Subtitles
    VideoOverlayButton.Speed -> BrokenIcons.Speed
    VideoOverlayButton.Repeat -> BrokenIcons.Repeat
    VideoOverlayButton.Ambient -> BrokenIcons.AmbientGlow
    VideoOverlayButton.PlayAsAudio -> BrokenIcons.Headphones
}

private fun videoOverlayButtonLabel(btn: VideoOverlayButton, str: AppStrings): String = when (btn) {
    VideoOverlayButton.Fullscreen -> str.videoBtnFullscreen
    VideoOverlayButton.Lock -> str.videoBtnLock
    VideoOverlayButton.Audio -> str.audioMenuLabel
    VideoOverlayButton.Subtitles -> str.subtitlesMenu
    VideoOverlayButton.Speed -> str.speedMenu
    VideoOverlayButton.Repeat -> str.repeatMenu
    VideoOverlayButton.Ambient -> str.videoAmbientMenu
    VideoOverlayButton.PlayAsAudio -> str.playAsAudio
}

@Composable
private fun VideoOverlayButtonsSettingsContent(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val density = LocalDensity.current

    val orderedButtons = remember(settings.videoOverlayButtonsOrder) {
        (settings.videoOverlayButtonsOrder + VideoOverlayButton.DEFAULT_ORDER)
            .mapNotNull { VideoOverlayButton.fromKey(it) }
            .distinct()
    }
    val enabledSet = remember(settings.videoOverlayButtonsEnabled) {
        settings.videoOverlayButtonsEnabled.toSet()
    }
    val activeButtons = remember(orderedButtons, enabledSet) {
        orderedButtons.filter { it.key in enabledSet }
    }

    var draggingKey by remember { mutableStateOf<String?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val rowStepPx = with(density) { 62.dp.toPx() }
    val isDefault = settings.videoOverlayButtonsOrder == VideoOverlayButton.DEFAULT_ORDER &&
        settings.videoOverlayButtonsEnabled.toSet() == VideoOverlayButton.DEFAULT_ENABLED.toSet()

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Live preview card (matching YouTube-inspired bottom bar)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = str.videoOverlayPreviewTitle,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = p.ink
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(106.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF283450), Color(0xFF141824), Color(0xFF0A0C12))
                        )
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(30.dp)
                                .clip(CircleShape)
                                .background(Color(0x73121419))
                                .border(1.dp, Color.White.copy(alpha = 0.18f), CircleShape)
                                .padding(horizontal = 11.dp)
                        ) {
                            Text(
                                text = "0:42 / 3:15",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White
                            )
                        }

                        if (activeButtons.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .height(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0x73121419))
                                    .border(1.dp, Color.White.copy(alpha = 0.20f), CircleShape)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 6.dp)
                            ) {
                                activeButtons.forEach { btn ->
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = videoOverlayButtonIcon(btn),
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            Text(
                                text = str.videoBtnNoneSelected,
                                fontSize = 11.sp,
                                color = Color(0x88FFFFFF),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Bottommost mini scrubber preview
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.fillMaxWidth().height(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(Color(0x4DFFFFFF))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.32f)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(p.accent)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.32f)
                                .wrapContentWidth(Alignment.End)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(Color.White)
                            )
                        }
                    }
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = str.videoOverlayDragHint,
                    fontSize = 12.sp,
                    color = p.muted,
                    modifier = Modifier.weight(1f)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (!isDefault) p.accentSoft else Color(0x16808080))
                        .clickable(enabled = !isDefault) {
                            onUpdate(
                                settings.copy(
                                    videoOverlayButtonsOrder = VideoOverlayButton.DEFAULT_ORDER,
                                    videoOverlayButtonsEnabled = VideoOverlayButton.DEFAULT_ENABLED
                                )
                            )
                        }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Icon(
                        imageVector = BrokenIcons.Restore,
                        contentDescription = null,
                        tint = if (!isDefault) p.accent else p.muted,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = str.videoOverlayReset,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (!isDefault) p.accent else p.muted
                    )
                }
            }

            val latestOrdered by rememberUpdatedState(orderedButtons)
            val latestSettings by rememberUpdatedState(settings)
            val latestOnUpdate by rememberUpdatedState(onUpdate)

            orderedButtons.forEach { btn ->
                key(btn.key) {
                    val isDragging = draggingKey == btn.key
                    val isEnabled = btn.key in enabledSet
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                                val sc = if (isDragging) 1.02f else 1f
                                scaleX = sc
                                scaleY = sc
                            }
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (isDragging) p.accentSoft else Color(0x1E808080))
                            .border(
                                width = if (isDragging) 1.2.dp else 0.dp,
                                color = if (isDragging) p.accent.copy(alpha = 0.65f) else Color.Transparent,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .padding(start = 4.dp, end = 10.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .pointerInput(btn.key) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            draggingKey = btn.key
                                            dragOffsetY = 0f
                                        },
                                        onDragEnd = {
                                            draggingKey = null
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            draggingKey = null
                                            dragOffsetY = 0f
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            if (draggingKey != btn.key) return@detectVerticalDragGestures
                                            dragOffsetY += dragAmount
                                            val list = latestOrdered.map { it.key }.toMutableList()
                                            val curIdx = list.indexOf(btn.key)
                                            if (curIdx >= 0) {
                                                if (dragOffsetY > rowStepPx && curIdx < list.lastIndex) {
                                                    val moved = list.removeAt(curIdx)
                                                    list.add(curIdx + 1, moved)
                                                    dragOffsetY -= rowStepPx
                                                    latestOnUpdate(latestSettings.copy(videoOverlayButtonsOrder = list))
                                                } else if (dragOffsetY < -rowStepPx && curIdx > 0) {
                                                    val moved = list.removeAt(curIdx)
                                                    list.add(curIdx - 1, moved)
                                                    dragOffsetY += rowStepPx
                                                    latestOnUpdate(latestSettings.copy(videoOverlayButtonsOrder = list))
                                                }
                                            }
                                        }
                                    )
                                }
                        ) {
                            Icon(
                                imageVector = BrokenIcons.DragHandle,
                                contentDescription = null,
                                tint = if (isDragging) p.accent else p.muted,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(if (isEnabled) p.accent.copy(alpha = 0.18f) else Color(0x1A808080))
                        ) {
                            Icon(
                                imageVector = videoOverlayButtonIcon(btn),
                                contentDescription = null,
                                tint = if (isEnabled) p.accent else p.muted,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Text(
                            text = videoOverlayButtonLabel(btn, str),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )

                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { checked ->
                                val next = enabledSet.toMutableSet()
                                if (checked) next.add(btn.key) else next.remove(btn.key)
                                onUpdate(
                                    settings.copy(
                                        videoOverlayButtonsEnabled = orderedButtons
                                            .map { it.key }
                                            .filter { it in next }
                                    )
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val s = vm.settings
    var activeSection by remember { mutableStateOf<SettingsSection?>(null) }
    var showSubtitlesPage by remember { mutableStateOf(false) }
    var showOverlayButtonsPage by remember { mutableStateOf(false) }
    var showLanguageSheet by remember { mutableStateOf(false) }
    var showRomanizeSheet by remember { mutableStateOf(false) }
    var showFontSheet by remember { mutableStateOf(false) }
    var showIconSheet by remember { mutableStateOf(false) }

    BackHandler(enabled = activeSection != null || showSubtitlesPage || showOverlayButtonsPage) {
        when {
            showSubtitlesPage -> showSubtitlesPage = false
            showOverlayButtonsPage -> showOverlayButtonsPage = false
            else -> activeSection = null
        }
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
        title = when {
            showSubtitlesPage -> str.subtitlesSettingsTitle
            showOverlayButtonsPage -> str.videoOverlayButtonsTitle
            else -> activeSection?.localizedTitle(str) ?: str.tabSettings
        },
        vm = vm,
        onBack = {
            when {
                showSubtitlesPage -> showSubtitlesPage = false
                showOverlayButtonsPage -> showOverlayButtonsPage = false
                activeSection != null -> activeSection = null
                else -> vm.popOverlay()
            }
        }
    ) {
        val pageKey = when {
            showSubtitlesPage -> "subtitles"
            showOverlayButtonsPage -> "overlay_buttons"
            else -> activeSection?.name ?: "root"
        }
        AnimatedContent(
            targetState = pageKey,
            transitionSpec = {
                val depth: (String) -> Int = { key ->
                    when (key) {
                        "root" -> 0
                        "subtitles", "overlay_buttons" -> 2
                        else -> 1
                    }
                }
                if (depth(targetState) >= depth(initialState)) {
                    (slideInHorizontally(spring(dampingRatio = 0.68f, stiffness = 520f)) { it / 5 } +
                        fadeIn(tween(150)) +
                        scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f))) togetherWith
                        (slideOutHorizontally(tween(140)) { -it / 6 } + fadeOut(tween(130)))
                } else {
                    (slideInHorizontally(spring(dampingRatio = 0.68f, stiffness = 520f)) { -it / 5 } +
                        fadeIn(tween(150)) +
                        scaleIn(initialScale = 0.94f, animationSpec = spring(dampingRatio = 0.68f, stiffness = 520f))) togetherWith
                        (slideOutHorizontally(tween(140)) { it / 6 } + fadeOut(tween(130)))
                }
            },
            label = "settingsSectionNav",
            modifier = Modifier.fillMaxSize()
        ) { currentKey ->
            val section = if (currentKey == "root" || currentKey == "subtitles" || currentKey == "overlay_buttons") {
                null
            } else {
                SettingsSection.valueOf(currentKey)
            }
            when {
                currentKey == "subtitles" -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp)
                    ) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Box(modifier = Modifier.padding(16.dp)) {
                                SubtitleStyleSettingsContent(
                                    settings = s,
                                    onUpdate = { vm.updateSettings(it) },
                                    showLivePreview = true,
                                    isDarkSurface = false
                                )
                            }
                        }
                    }
                }
                currentKey == "overlay_buttons" -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp)
                    ) {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Box(modifier = Modifier.padding(16.dp)) {
                                VideoOverlayButtonsSettingsContent(
                                    settings = s,
                                    onUpdate = { vm.updateSettings(it) }
                                )
                            }
                        }
                    }
                }
                section == null -> {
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
                                hasShadow = false,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .springPress(interaction, 0.955f)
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
                                            text = item.localizedTitle(str),
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = p.ink
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = item.localizedSubtitle(str),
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

                section == SettingsSection.Appearance -> {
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
                                    label = str.themeLabelTitle,
                                    options = ThemeMode.entries.map { str.themeLabel(it) },
                                    selectedIndex = ThemeMode.entries.indexOf(s.theme).coerceAtLeast(0),
                                    onSelect = { idx -> vm.updateSettings(s.copy(theme = ThemeMode.entries[idx])) }
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x1E808080))
                                        .clickable { showLanguageSheet = true }
                                        .padding(horizontal = 12.dp, vertical = 12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(str.appLanguage, fontWeight = FontWeight.SemiBold, color = p.ink)
                                        Text(
                                            text = str.languageDisplayLabel(s.language),
                                            fontSize = 12.sp,
                                            color = p.accent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = BrokenIcons.ChevronRight,
                                        contentDescription = str.chooseLanguageDesc,
                                        tint = p.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                val activeFontLabel = if (s.appFont == AppFont.Custom && !s.customFontName.isNullOrBlank()) {
                                    "${s.customFontName} (.ttf)"
                                } else {
                                    s.appFont.label
                                }
                                var showFontTuning by remember { mutableStateOf(false) }
                                val chevronRotation by animateFloatAsState(
                                    targetValue = if (showFontTuning) 180f else 0f,
                                    animationSpec = tween(180),
                                    label = "fontTuningChevron"
                                )
                                val weightOptions = listOf(400, 500, 600, 700)
                                val weightLabel: (Int) -> String = { w ->
                                    when (w) {
                                        500 -> str.fontWeightMedium
                                        600 -> str.fontWeightSemiBold
                                        700 -> str.fontWeightBold
                                        else -> str.fontWeightNormal
                                    }
                                }
                                val isMultiWeightFont = s.appFont == AppFont.Outfit ||
                                    s.appFont == AppFont.PlusJakartaSans ||
                                    s.appFont == AppFont.TurretRoad ||
                                    s.appFont == AppFont.Comfortaa
                                val hasCustomTuning = kotlin.math.abs(s.appFontSizeScale - 1.0f) > 0.005f ||
                                    kotlin.math.abs(s.appFontLineHeightScale - 1.0f) > 0.005f ||
                                    s.appFontWeight != 400

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x1E808080))
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { showFontSheet = true }
                                                .padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 6.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(str.appFont, fontWeight = FontWeight.SemiBold, color = p.ink)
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
                                                contentDescription = str.chooseAppFontDesc,
                                                tint = p.muted,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }

                                        Box(
                                            modifier = Modifier
                                                .width(1.dp)
                                                .height(26.dp)
                                                .background(p.muted.copy(alpha = 0.22f))
                                        )

                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(width = 46.dp, height = 52.dp)
                                                .clickable { showFontTuning = !showFontTuning }
                                        ) {
                                            Icon(
                                                imageVector = BrokenIcons.KeyboardArrowDown,
                                                contentDescription = str.fontTuningDesc,
                                                tint = if (showFontTuning || hasCustomTuning) p.accent else p.muted,
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .rotate(chevronRotation)
                                            )
                                        }
                                    }

                                    AnimatedVisibility(
                                        visible = showFontTuning,
                                        enter = expandVertically(tween(200)) + fadeIn(tween(180)),
                                        exit = shrinkVertically(tween(160)) + fadeOut(tween(140))
                                    ) {
                                        Column(
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(1.dp)
                                                    .background(p.muted.copy(alpha = 0.16f))
                                            )

                                            SliderOptionColumn(
                                                title = str.fontSizeLabel,
                                                valueLabel = "${(s.appFontSizeScale.coerceIn(0.85f, 1.25f) * 100f).roundToInt()}%",
                                                value = s.appFontSizeScale.coerceIn(0.85f, 1.25f),
                                                range = 0.85f..1.25f,
                                                onValueChange = { raw ->
                                                    val snapped = ((raw * 100f).roundToInt() / 100f).coerceIn(0.85f, 1.25f)
                                                    vm.updateSettings(s.copy(appFontSizeScale = snapped))
                                                }
                                            )

                                            SliderOptionColumn(
                                                title = str.fontLineHeightLabel,
                                                valueLabel = "${(s.appFontLineHeightScale.coerceIn(0.85f, 1.40f) * 100f).roundToInt()}%",
                                                value = s.appFontLineHeightScale.coerceIn(0.85f, 1.40f),
                                                range = 0.85f..1.40f,
                                                onValueChange = { raw ->
                                                    val snapped = ((raw * 100f).roundToInt() / 100f).coerceIn(0.85f, 1.40f)
                                                    vm.updateSettings(s.copy(appFontLineHeightScale = snapped))
                                                }
                                            )

                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                val currentWeightIdx = weightOptions.indexOf(s.appFontWeight).coerceAtLeast(0)
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(str.fontWeightLabel, color = p.ink, modifier = Modifier.weight(1f))
                                                    Text(
                                                        text = weightLabel(weightOptions[currentWeightIdx]),
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (isMultiWeightFont) p.accent else p.muted
                                                    )
                                                }
                                                Slider(
                                                    value = currentWeightIdx.toFloat(),
                                                    onValueChange = { raw ->
                                                        val idx = raw.roundToInt().coerceIn(0, weightOptions.lastIndex)
                                                        val nextWeight = weightOptions[idx]
                                                        if (nextWeight != s.appFontWeight) {
                                                            vm.updateSettings(s.copy(appFontWeight = nextWeight))
                                                        }
                                                    },
                                                    valueRange = 0f..weightOptions.lastIndex.toFloat(),
                                                    steps = weightOptions.size - 2
                                                )
                                                if (!isMultiWeightFont) {
                                                    Text(
                                                        text = str.fontWeightSingleNote,
                                                        fontSize = 11.sp,
                                                        color = p.muted
                                                    )
                                                }
                                            }

                                            Row(
                                                horizontalArrangement = Arrangement.End,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(if (hasCustomTuning) p.accentSoft else Color(0x16808080))
                                                        .clickable(enabled = hasCustomTuning) {
                                                            vm.updateSettings(
                                                                s.copy(
                                                                    appFontSizeScale = 1.0f,
                                                                    appFontLineHeightScale = 1.0f,
                                                                    appFontWeight = 400
                                                                )
                                                            )
                                                        }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = BrokenIcons.Restore,
                                                        contentDescription = null,
                                                        tint = if (hasCustomTuning) p.accent else p.muted,
                                                        modifier = Modifier.size(14.dp)
                                                    )
                                                    Text(
                                                        text = str.resetFontSettings,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (hasCustomTuning) p.accent else p.muted
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x1E808080))
                                        .clickable { showIconSheet = true }
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    AppIconPreviewBadge(variant = s.appIcon, size = 34.dp)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(str.appIconTitle, fontWeight = FontWeight.SemiBold, color = p.ink)
                                        Text(
                                            text = str.appIconLabel(s.appIcon),
                                            fontSize = 12.sp,
                                            color = p.accent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = BrokenIcons.ChevronRight,
                                        contentDescription = str.appIconTitle,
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
                                        Text(str.wallpaperLabel, color = p.ink, modifier = Modifier.weight(1f))
                                        if (s.customWallpaperPath != null) {
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(11.dp))
                                                    .background(Color(0x26808080))
                                                    .clickable { vm.clearCustomWallpaper() }
                                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                                            ) {
                                                Text(str.reset, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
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
                                            Text(str.choosePhoto, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.accent)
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
                                                        text = str.wallpaperLabel(style),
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
                                        title = str.wallpaperDim,
                                        valueLabel = "${(s.wallpaperDim * 100).roundToInt()}%",
                                        value = s.wallpaperDim,
                                        range = 0f..0.65f,
                                        onValueChange = { vm.updateSettings(s.copy(wallpaperDim = it)) }
                                    )
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(str.glassStyle, color = p.ink)
                                    val glassPresets = listOf(
                                        Triple(str.glassPresetClear, 2f to 0.24f, 1.05f),
                                        Triple(str.glassPresetSoft, 6f to 0.36f, 0.85f),
                                        Triple(str.glassPresetFrosted, 18f to 0.60f, 0.45f)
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
                                    title = str.liquidRefraction,
                                    valueLabel = "${(s.glassRefraction * 100).roundToInt()}%",
                                    value = s.glassRefraction,
                                    range = 0f..1.20f,
                                    onValueChange = { vm.updateSettings(s.copy(glassRefraction = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.chromaticAberrationTitle,
                                    subtitle = str.chromaticAberrationSub,
                                    checked = s.chromaticAberrationEnabled,
                                    onCheckedChange = { vm.updateSettings(s.copy(chromaticAberrationEnabled = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.glass3dEffectTitle,
                                    subtitle = str.glass3dEffectSub,
                                    checked = s.glass3dEffect,
                                    onCheckedChange = { vm.updateSettings(s.copy(glass3dEffect = it)) }
                                )

                                SliderOptionColumn(
                                    title = str.glassBlur,
                                    valueLabel = "${s.blurRadius.roundToInt()} dp",
                                    value = s.blurRadius,
                                    range = 0f..36f,
                                    onValueChange = { vm.updateSettings(s.copy(blurRadius = it)) }
                                )

                                SliderOptionColumn(
                                    title = str.glassOpacity,
                                    valueLabel = "${(s.glassOpacity * 100).roundToInt()}%",
                                    value = s.glassOpacity,
                                    range = 0.10f..0.95f,
                                    onValueChange = { vm.updateSettings(s.copy(glassOpacity = it)) }
                                )

                                SegmentedOptionRow(
                                    label = str.cornerStyle,
                                    options = CornerStyle.entries.map { str.cornerLabel(it) },
                                    selectedIndex = CornerStyle.entries.indexOf(s.cornerStyle).coerceAtLeast(0),
                                    onSelect = { idx -> vm.updateSettings(s.copy(cornerStyle = CornerStyle.entries[idx])) }
                                )

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(str.accentPresets, color = p.ink, modifier = Modifier.weight(1f))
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
                                    title = str.customAccentHue,
                                    valueLabel = "${s.accentHue.roundToInt()}°",
                                    value = s.accentHue,
                                    range = 0f..360f,
                                    onValueChange = { vm.updateSettings(s.copy(accentHue = it)) }
                                )
                            }
                        }
                    }
                }

                section == SettingsSection.Layout -> {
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
                                    label = str.startScreen,
                                    options = listOf(str.tabHome, str.tabBrowse),
                                    selectedIndex = s.defaultTab.coerceIn(0, 1),
                                    onSelect = { idx -> vm.updateSettings(s.copy(defaultTab = idx)) }
                                )

                                SegmentedOptionRow(
                                    label = str.gridColumns,
                                    options = listOf(str.colsCount(2), str.colsCount(3)),
                                    selectedIndex = if (s.gridColumns == 3) 1 else 0,
                                    onSelect = { idx -> vm.updateSettings(s.copy(gridColumns = if (idx == 1) 3 else 2)) }
                                )

                                SwitchOptionRow(
                                    title = str.compactListDensity,
                                    subtitle = str.compactListSub,
                                    checked = s.compactRows,
                                    onCheckedChange = { vm.updateSettings(s.copy(compactRows = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.showFolderItemCountTitle,
                                    subtitle = str.showFolderItemCountSub,
                                    checked = s.showFolderItemCount,
                                    onCheckedChange = { vm.updateSettings(s.copy(showFolderItemCount = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.showModifiedDatesTitle,
                                    subtitle = str.showModifiedDatesSub,
                                    checked = s.showModifiedDates,
                                    onCheckedChange = { vm.updateSettings(s.copy(showModifiedDates = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.showFileExtensions,
                                    subtitle = str.showExtensionsSub,
                                    checked = s.showFileExtensions,
                                    onCheckedChange = { vm.updateSettings(s.copy(showFileExtensions = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.calcFolderSizes,
                                    subtitle = str.calcFolderSizesSub,
                                    checked = s.computeFolderSizes,
                                    onCheckedChange = { vm.updateSettings(s.copy(computeFolderSizes = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.homeRecentCarousel,
                                    checked = s.showRecentCarousel,
                                    onCheckedChange = { vm.updateSettings(s.copy(showRecentCarousel = it)) }
                                )

                                if (s.showRecentCarousel) {
                                    SegmentedOptionRow(
                                        label = str.recentCarouselStyleTitle,
                                        options = listOf(str.recentStyleCoverFlow, str.recentStyleSideBySide),
                                        selectedIndex = if (s.recentCarouselCoverFlow) 0 else 1,
                                        onSelect = { idx ->
                                            vm.updateSettings(s.copy(recentCarouselCoverFlow = (idx == 0)))
                                        }
                                    )
                                }

                                SwitchOptionRow(
                                    title = str.homePinnedBar,
                                    checked = s.showPinnedBar,
                                    onCheckedChange = { vm.updateSettings(s.copy(showPinnedBar = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.hideSystemNavBarTitle,
                                    subtitle = str.hideSystemNavBarSub,
                                    checked = s.hideSystemNavBar,
                                    onCheckedChange = { vm.updateSettings(s.copy(hideSystemNavBar = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.hideStatusBarTitle,
                                    subtitle = str.hideStatusBarSub,
                                    checked = s.hideStatusBar,
                                    onCheckedChange = { vm.updateSettings(s.copy(hideStatusBar = it)) }
                                )
                            }
                        }
                    }
                }

                section == SettingsSection.Storage -> {
                    val behaviorCtx = LocalContext.current
                    val shizukuStatus = vm.shizukuState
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
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                                SwitchOptionRow(
                                    title = str.showHiddenFiles,
                                    subtitle = str.showHiddenSub,
                                    checked = s.showHidden,
                                    onCheckedChange = { vm.updateSettings(s.copy(showHidden = it)) }
                                )

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    SliderOptionColumn(
                                        title = str.largeFilesThreshold,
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
                                    title = str.openWithSystemDefaultsTitle,
                                    subtitle = str.openWithSystemDefaultsSub,
                                    checked = s.openWithSystemDefaults,
                                    onCheckedChange = { vm.updateSettings(s.copy(openWithSystemDefaults = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.enableRecycleBinTitle,
                                    subtitle = str.enableRecycleBinSub,
                                    checked = s.recycleBinEnabled,
                                    onCheckedChange = { vm.updateSettings(s.copy(recycleBinEnabled = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.confirmBeforeDelete,
                                    subtitle = str.confirmDeleteSub,
                                    checked = s.confirmBeforeDelete,
                                    onCheckedChange = { vm.updateSettings(s.copy(confirmBeforeDelete = it)) }
                                )

                                if (s.recycleBinEnabled) {
                                    SegmentedOptionRow(
                                        label = str.emptyBinAfter,
                                        options = listOf(7, 14, 30).map { str.daysShort(it) },
                                        selectedIndex = listOf(7, 14, 30).indexOf(s.binRetentionDays).let { if (it >= 0) it else 1 },
                                        onSelect = { idx -> vm.updateSettings(s.copy(binRetentionDays = listOf(7, 14, 30)[idx])) }
                                    )
                                }
                            }
                        }

                        // Unified Storage & System Card (Root/Shizuku + Permissions, Cache & Reset)
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                                Text(str.storageSystemTitle, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)

                                SwitchOptionRow(
                                    title = str.rootModeShizuku,
                                    subtitle = str.rootModeSub,
                                    checked = s.rootModeEnabled,
                                    onCheckedChange = { enabled -> vm.setRootModeEnabled(enabled) }
                                )

                                val (statusText, statusColor) = when (shizukuStatus) {
                                    ShizukuConnectionState.ConnectedRoot -> str.shizukuConnectedRoot to Color(0xFF17B88A)
                                    ShizukuConnectionState.ConnectedShell -> str.shizukuConnectedShell to Color(0xFFF59E0B)
                                    ShizukuConnectionState.Connecting -> str.shizukuConnecting to p.accent
                                    ShizukuConnectionState.PermissionRequired -> str.shizukuPermRequired to Color(0xFFF59E0B)
                                    ShizukuConnectionState.NotRunning -> str.shizukuNotRunning to Color(0xFFE5484D)
                                    ShizukuConnectionState.NotInstalled -> str.shizukuNotInstalled to Color(0xFFE5484D)
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(str.shizukuStatus, fontSize = 13.sp, color = p.muted)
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
                                                    text = str.shizukuAdbHint,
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
                                                Text(str.browseRootBtn, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.accent)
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
                                                Text(str.authorizeShizuku, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.accent)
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
                                                    Text(str.openShizuku, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.accent)
                                                }
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier
                                                        .weight(0.6f)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(Color(0x22808080))
                                                        .border(1.dp, p.cardBorder, RoundedCornerShape(14.dp))
                                                        .clickable { vm.retryShizukuConnection() }
                                                        .padding(vertical = 10.dp)
                                                ) {
                                                    Text(str.retry, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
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
                                                            behaviorCtx.startActivity(
                                                                Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/download/")).apply {
                                                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                }
                                                            )
                                                        } catch (_: Exception) {
                                                            vm.showToast(str.toastCouldNotOpenLink)
                                                        }
                                                    }
                                                    .padding(vertical = 10.dp)
                                            ) {
                                                Text(str.downloadShizuku, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.accent)
                                            }
                                        }
                                        ShizukuConnectionState.Connecting -> {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(Color(0x22808080))
                                                    .border(1.dp, p.cardBorder, RoundedCornerShape(14.dp))
                                                    .clickable { vm.retryShizukuConnection() }
                                                    .padding(vertical = 10.dp)
                                            ) {
                                                Text(str.retry, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                                            }
                                        }
                                    }

                                    Text(
                                        text = str.shizukuRootBarHint,
                                        fontSize = 11.sp,
                                        color = p.muted
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(p.cardBorder.copy(alpha = 0.55f))
                                )

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(str.allFilesAccess, fontWeight = FontWeight.SemiBold, color = p.ink)
                                        Text("MANAGE_EXTERNAL_STORAGE", fontSize = 11.sp, color = p.muted)
                                    }
                                    Text(
                                        text = if (vm.hasAccess) str.grantedLabel else str.requiredLabel,
                                        fontWeight = FontWeight.Bold,
                                        color = if (vm.hasAccess) Color(0xFF17B88A) else Color(0xFFE5484D)
                                    )
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(str.thumbMediaCache, color = p.ink)
                                        Text(
                                            text = if (vm.thumbCacheBytes > 0L) str.cacheStatus(formatBytes(vm.thumbCacheBytes)) else str.cacheEmptyLimit,
                                            fontSize = 11.sp,
                                            color = p.muted
                                        )
                                    }
                                    val clearInteraction = remember { MutableInteractionSource() }
                                    Box(
                                        modifier = Modifier
                                            .springPress(clearInteraction, 0.88f)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(p.accentSoft)
                                            .clickable(interactionSource = clearInteraction, indication = null) { vm.clearThumbnailCache() }
                                            .padding(horizontal = 12.dp, vertical = 7.dp)
                                    ) {
                                        Text(str.clearCache, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.accent)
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
                                    Text(str.resetAllSettings, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFE5484D))
                                }
                            }
                        }
                    }
                }

                section == SettingsSection.Behavior -> {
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
                                    label = str.exitBehaviorTitle,
                                    options = listOf(str.exitInstant, str.exitDoublePress, str.exitAskConfirm),
                                    selectedIndex = ExitBehavior.entries.indexOf(s.exitBehavior).coerceAtLeast(0),
                                    onSelect = { idx -> vm.updateSettings(s.copy(exitBehavior = ExitBehavior.entries[idx])) }
                                )

                                SwitchOptionRow(
                                    title = str.keepScreenOnTitle,
                                    subtitle = str.keepScreenOnSub,
                                    checked = s.keepScreenOnMedia,
                                    onCheckedChange = { vm.updateSettings(s.copy(keepScreenOnMedia = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.extractIntoSubfolderTitle,
                                    subtitle = str.extractIntoSubfolderSub,
                                    checked = s.extractIntoSubfolder,
                                    onCheckedChange = { vm.updateSettings(s.copy(extractIntoSubfolder = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.extractInExtractedTitle,
                                    subtitle = str.extractInExtractedSub,
                                    checked = s.extractInExtractedFolder,
                                    onCheckedChange = { vm.updateSettings(s.copy(extractInExtractedFolder = it)) }
                                )

                                OutlinedTextField(
                                    value = s.extractDest,
                                    onValueChange = { vm.updateSettings(s.copy(extractDest = it)) },
                                    label = { Text(str.defaultExtractFolder) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                SwitchOptionRow(
                                    title = str.hapticFeedbackTitle,
                                    subtitle = str.hapticFeedbackSub,
                                    checked = s.hapticsEnabled,
                                    onCheckedChange = { vm.updateSettings(s.copy(hapticsEnabled = it)) }
                                )
                            }
                        }
                    }
                }

                section == SettingsSection.AudioVideoPlayer -> {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp)
                    ) {
                        // Audio Player Settings Card
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                                Text(str.audioPlayerSettingsTitle, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)

                                SliderOptionColumn(
                                    title = str.lyricsFontSize,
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
                                        Text(str.romanizeLyrics, fontWeight = FontWeight.SemiBold, color = p.ink)
                                        Text(
                                            text = str.romanizeLabel(s.romanizeMode),
                                            fontSize = 12.sp,
                                            color = p.accent
                                        )
                                    }
                                    Icon(
                                        imageVector = BrokenIcons.ChevronRight,
                                        contentDescription = str.chooseRomanizeDesc,
                                        tint = p.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                SwitchOptionRow(
                                    title = str.audioCrossfadeTitle,
                                    subtitle = str.audioCrossfadeSub,
                                    checked = s.audioCrossfade,
                                    onCheckedChange = { vm.updateSettings(s.copy(audioCrossfade = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.musicDoubleTapSeekTitle,
                                    subtitle = str.musicDoubleTapSeekSub,
                                    checked = s.musicDoubleTapSeek,
                                    onCheckedChange = { vm.updateSettings(s.copy(musicDoubleTapSeek = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.showAudioCodecTitle,
                                    subtitle = str.showAudioCodecSub,
                                    checked = s.showAudioCodec,
                                    onCheckedChange = { vm.updateSettings(s.copy(showAudioCodec = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.showLyricPreviewTitle,
                                    subtitle = str.showLyricPreviewSub,
                                    checked = s.showLyricPreview,
                                    onCheckedChange = { vm.updateSettings(s.copy(showLyricPreview = it)) }
                                )
                            }
                        }

                        // Video Player Settings Card
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                                Text(str.videoPlayerSettingsTitle, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)

                                SwitchOptionRow(
                                    title = str.videoAlwaysStretchTitle,
                                    subtitle = str.videoAlwaysStretchSub,
                                    checked = s.videoAlwaysStretch,
                                    onCheckedChange = { vm.updateSettings(s.copy(videoAlwaysStretch = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.videoAmbientModeTitle,
                                    subtitle = str.videoAmbientModeSub,
                                    checked = s.videoAmbientMode,
                                    onCheckedChange = { vm.updateSettings(s.copy(videoAmbientMode = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.videoSeekPreviewTitle,
                                    subtitle = str.videoSeekPreviewSub,
                                    checked = s.videoSeekPreview,
                                    onCheckedChange = { vm.updateSettings(s.copy(videoSeekPreview = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.videoBrightnessVolumeTitle,
                                    subtitle = str.videoBrightnessVolumeSub,
                                    checked = s.videoBrightnessVolumeGestures,
                                    onCheckedChange = { vm.updateSettings(s.copy(videoBrightnessVolumeGestures = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.videoHold2xTitle,
                                    subtitle = str.videoHold2xSub,
                                    checked = s.videoHold2xSpeed,
                                    onCheckedChange = { vm.updateSettings(s.copy(videoHold2xSpeed = it)) }
                                )

                                SwitchOptionRow(
                                    title = str.showVideoCodecTitle,
                                    subtitle = str.showVideoCodecSub,
                                    checked = s.showVideoCodec,
                                    onCheckedChange = { vm.updateSettings(s.copy(showVideoCodec = it)) }
                                )

                                val skipOptions = listOf(2, 5, 10, 20)
                                SegmentedOptionRow(
                                    label = str.videoSkipIntervalTitle,
                                    options = skipOptions.map { "${it}s" },
                                    selectedIndex = skipOptions.indexOf(s.videoSkipSeconds).let { if (it >= 0) it else 2 },
                                    onSelect = { idx -> vm.updateSettings(s.copy(videoSkipSeconds = skipOptions[idx])) }
                                )

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x1E808080))
                                        .clickable { showSubtitlesPage = true }
                                        .padding(horizontal = 12.dp, vertical = 12.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(p.accent.copy(alpha = 0.16f))
                                    ) {
                                        Icon(
                                            imageVector = BrokenIcons.Subtitles,
                                            contentDescription = null,
                                            tint = p.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(str.subtitlesSettingsTitle, fontWeight = FontWeight.SemiBold, color = p.ink)
                                        Text(
                                            text = str.subtitlesSettingsSub,
                                            fontSize = 12.sp,
                                            color = p.muted
                                        )
                                    }
                                    Icon(
                                        imageVector = BrokenIcons.ChevronRight,
                                        contentDescription = str.subtitlesSettingsTitle,
                                        tint = p.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Color(0x1E808080))
                                        .clickable { showOverlayButtonsPage = true }
                                        .padding(horizontal = 12.dp, vertical = 12.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(p.accent.copy(alpha = 0.16f))
                                    ) {
                                        Icon(
                                            imageVector = BrokenIcons.Fullscreen,
                                            contentDescription = null,
                                            tint = p.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(str.videoOverlayButtonsTitle, fontWeight = FontWeight.SemiBold, color = p.ink)
                                        Text(
                                            text = str.videoOverlayButtonsSub,
                                            fontSize = 12.sp,
                                            color = p.muted
                                        )
                                    }
                                    Icon(
                                        imageVector = BrokenIcons.ChevronRight,
                                        contentDescription = str.videoOverlayButtonsTitle,
                                        tint = p.muted,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                section == SettingsSection.PowerTools -> {
                    var showPasskeySetup by remember { mutableStateOf(false) }
                    var isChangingPasskey by remember { mutableStateOf(false) }
                    var showPasskeyVerify by remember { mutableStateOf(false) }
                    var showDisableWalletConfirm by remember { mutableStateOf(false) }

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
                                Text(str.privateWallet, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)

                                SwitchOptionRow(
                                    title = str.enablePrivateWallet,
                                    subtitle = str.enableWalletSub,
                                    checked = s.privateWalletEnabled,
                                    onCheckedChange = { enable ->
                                        when {
                                            enable && !vm.hasWalletPasskey -> {
                                                isChangingPasskey = false
                                                showPasskeySetup = true
                                            }
                                            !enable && vm.hasWalletPasskey -> {
                                                showDisableWalletConfirm = true
                                            }
                                            else -> vm.setPrivateWalletEnabled(enable)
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
                                            text = if (vm.hasWalletPasskey) str.changePasskey else str.setupPasskey,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = p.ink
                                        )
                                        Text(
                                            text = if (vm.hasWalletPasskey) str.passkeyConfigured else str.passkeyRequiredSub,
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
                                            text = str.privateWallet,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = p.accent,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = BrokenIcons.ChevronRight,
                                            contentDescription = str.openWalletDesc,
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

                        if (showDisableWalletConfirm) {
                            androidx.compose.material3.AlertDialog(
                                onDismissRequest = { showDisableWalletConfirm = false },
                                containerColor = p.overlayBg,
                                modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
                                titleContentColor = p.ink,
                                textContentColor = p.ink,
                                title = {
                                    Text(
                                        text = str.walletDisableTitle,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.ink
                                    )
                                },
                                text = {
                                    Text(
                                        text = str.walletDisableBody,
                                        fontSize = 13.sp,
                                        color = p.muted,
                                        lineHeight = 18.sp
                                    )
                                },
                                dismissButton = {
                                    TextButton(onClick = { showDisableWalletConfirm = false }) {
                                        Text(str.cancel, color = p.muted)
                                    }
                                },
                                confirmButton = {
                                    TextButton(
                                        onClick = {
                                            showDisableWalletConfirm = false
                                            vm.setPrivateWalletEnabled(false)
                                        }
                                    ) {
                                        Text(
                                            text = str.walletDisableConfirm,
                                            color = Color(0xFFEF4444),
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            )
                        }

                        // HTTPS Web Sharing Card right inside Power Tools
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            val webScheme = if (s.webShareHttps) "https" else "http"
                            val webUrl = "$webScheme://${vm.webShareIp}:${s.webSharePort}"
                            val wsCtx = LocalContext.current
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val badgeCol = if (vm.webShareRunning) Color(0xFF17B88A) else Color(0xFF0EA5E9)
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(badgeCol.copy(alpha = 0.16f))
                                    ) {
                                        Icon(
                                            imageVector = if (s.webShareHttps) BrokenIcons.Lock else BrokenIcons.Wifi,
                                            contentDescription = null,
                                            tint = badgeCol,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(str.webShare, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink)
                                        Text(
                                            text = if (vm.webShareRunning) webUrl else str.webShareStoppedDesc,
                                            fontSize = 11.5.sp,
                                            color = if (vm.webShareRunning) Color(0xFF17B88A) else p.muted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Switch(
                                        checked = vm.webShareRunning,
                                        enabled = !vm.webShareStarting,
                                        onCheckedChange = { vm.toggleWebShareServer(it) }
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(15.dp))
                                            .background(p.accentSoft)
                                            .border(1.dp, p.accent.copy(alpha = 0.6f), RoundedCornerShape(15.dp))
                                            .clickable { vm.openOverlay(OverlayScreen.WebShare) }
                                            .padding(horizontal = 14.dp, vertical = 12.dp)
                                    ) {
                                        Icon(
                                            imageVector = BrokenIcons.Wifi,
                                            contentDescription = null,
                                            tint = p.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = str.webShareOpenMenuBtn,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = p.accent,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Icon(
                                            imageVector = BrokenIcons.ChevronRight,
                                            contentDescription = null,
                                            tint = p.accent,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    if (vm.webShareRunning) {
                                        GlassCircleButton(
                                            icon = BrokenIcons.ContentCopy,
                                            contentDescription = str.webShareCopyUrl,
                                            size = 42.dp,
                                            onClick = {
                                                copyToClipboard(wsCtx, "Glimpse Web Share", webUrl)
                                                vm.showToast(str.toastWebShareCopied)
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(16.dp)) {
                                Text(str.ftpServerSettingsTitle, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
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
                                    label = { Text(str.ftpPortLabel) },
                                    isError = portInvalid,
                                    supportingText = if (portInvalid) {
                                        { Text(str.ftpPortError, fontSize = 11.sp) }
                                    } else null,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = s.ftpUser,
                                    onValueChange = { vm.updateSettings(s.copy(ftpUser = it)) },
                                    label = { Text(str.ftpUserLabel) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                OutlinedTextField(
                                    value = s.ftpPass,
                                    onValueChange = { vm.updateSettings(s.copy(ftpPass = it)) },
                                    label = { Text(str.ftpPasswordLabel) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }

                section == SettingsSection.AppAndDeveloper -> {
                    AppAndDeveloperMenu(vm = vm)
                }
            }
        }

        if (showLanguageSheet) {
            AppLanguageBottomSheet(
                currentLanguage = s.language,
                onSelectLanguage = { lang ->
                    vm.updateSettings(s.copy(language = lang))
                    showLanguageSheet = false
                },
                onDismiss = { showLanguageSheet = false }
            )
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

        if (showIconSheet) {
            AppIconBottomSheet(
                currentIcon = s.appIcon,
                onSelectIcon = { variant ->
                    vm.selectAppIcon(variant)
                    showIconSheet = false
                },
                onDismiss = { showIconSheet = false }
            )
        }
    }
}

@Composable
private fun AppAndDeveloperMenu(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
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
            vm.showToast(str.toastCouldNotOpenLink)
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
                    text = str.appName,
                    fontSize = 23.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = p.ink
                )

                Text(
                    text = str.appTagline,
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

                    val dlCount = vm.totalGlimpseDownloads
                    if (dlCount != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0x22808080))
                                .border(1.dp, p.cardBorder, CircleShape)
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = str.downloadsOnlyLabel(AppUpdateManager.formatDownloadCount(dlCount)),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.ink,
                                maxLines = 1
                            )
                        }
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
                    Text(str.appUpdates, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
                    if (hasUpdate && rel != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(p.accentSoft)
                                .border(1.dp, p.accent, CircleShape)
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = str.newTagBadge(rel.tagName),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = p.accent
                            )
                        }
                    }
                }

                val statusTitle = when {
                    vm.isDownloadingUpdate -> str.downloadingTag(rel?.tagName ?: "")
                    vm.isCheckingUpdate -> str.checkingReleases
                    hasUpdate && rel != null -> str.updateAvailableTag(rel.tagName)
                    rel != null -> str.latestReleaseTag(rel.tagName)
                    vm.updateCheckError != null -> vm.updateCheckError!!
                    else -> str.checkGithubPrompt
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
                        str.apkSizeInstalled(sz, versionName)
                    }
                    else -> str.installedVersion(versionName, versionCode)
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(statusTitle, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = p.ink)
                    Text(statusSub, fontSize = 12.sp, color = p.muted)
                }

                if (hasUpdate && rel != null && rel.changelog.isNotEmpty() && !vm.isDownloadingUpdate) {
                    val formattedNotes = remember(rel.changelog, p.ink, p.accent, p.isDark) {
                        parseChangelogMarkdown(
                            raw = rel.changelog,
                            headingColor = p.ink,
                            codeBg = if (p.isDark) Color(0x33FFFFFF) else Color(0x18000000),
                            codeColor = p.accent
                        )
                    }
                    Text(
                        text = formattedNotes,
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
                                        vm.isDownloadingUpdate -> str.downloading
                                        isDownloaded -> str.installApk
                                        else -> str.downloadAndInstall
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
                            text = if (vm.isCheckingUpdate) str.checking else if (hasUpdate) str.recheck else str.checkForUpdates,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = p.ink
                        )
                    }
                }

                SwitchOptionRow(
                    title = str.neverPromptHome,
                    subtitle = str.neverPromptHomeSub,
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
                Text(str.aboutGlimpse, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)

                AboutDetailRow(label = str.pkgLabel, value = ctx.packageName)
                AboutDetailRow(label = str.frameworkLabel, value = str.frameworkValue)
                AboutDetailRow(label = str.mediaEngineLabel, value = str.mediaEngineValue)
                AboutDetailRow(
                    label = str.githubRepoLabel,
                    value = "DhruvilGovani/Glimpse",
                    valueColor = p.accent,
                    onClick = { openExternalUrl("https://github.com/DhruvilGovani/Glimpse") }
                )
            }
        }

        // 3. Sole Developer Card & Social Handles
        GlassCard(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(16.dp)) {
                Text(str.soleDeveloper, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)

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
                            text = str.devRoleSubtitle,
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
            maxLines = 1,
            softWrap = false
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.End,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = value,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = valueColor ?: p.ink,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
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
    val str = LocalAppStrings.current
    var selectedEntries by remember(item.fullRelativePath) { mutableStateOf<Set<String>>(emptySet()) }
    var showUnlockDialog by remember(item.fullRelativePath) { mutableStateOf(false) }

    LaunchedEffect(vm.archiveInspectNeedsPassword, vm.archiveInspectWrongPassword) {
        if (vm.archiveInspectNeedsPassword) {
            showUnlockDialog = true
        }
    }

    if (showUnlockDialog) {
        ArchivePasswordDialog(
            archiveName = item.name,
            wrongPassword = vm.archiveInspectWrongPassword,
            onDismiss = { showUnlockDialog = false },
            onSubmit = { entered ->
                showUnlockDialog = false
                vm.loadArchiveEntries(item, password = entered)
            }
        )
    }

    OverlayShell(title = item.name, vm = vm, onBack = { vm.popOverlay() }) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (selectedEntries.isNotEmpty()) {
                        str.selectedCount(selectedEntries.size)
                    } else {
                        str.zipSummary(vm.zipEntries.size, formatBytes(item.size))
                    },
                    fontSize = 13.sp,
                    color = if (selectedEntries.isNotEmpty()) p.accent else p.muted
                )
                if (vm.zipEntries.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (selectedEntries.isNotEmpty()) {
                            Text(
                                text = str.clear,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.muted,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selectedEntries = emptySet() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                        if (selectedEntries.size < vm.zipEntries.size) {
                            Text(
                                text = str.selectAll,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selectedEntries = vm.zipEntries.map { it.name }.toSet() }
                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            when {
                vm.isArchiveInspectLoading -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Text(str.loadingFile, color = p.muted)
                    }
                }
                vm.archiveInspectNeedsPassword -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(horizontal = 20.dp)
                        ) {
                            Icon(
                                imageVector = BrokenIcons.Lock,
                                contentDescription = null,
                                tint = p.accent,
                                modifier = Modifier.size(34.dp)
                            )
                            Text(
                                text = str.archiveLockedPrompt,
                                color = p.muted,
                                fontSize = 13.5.sp,
                                textAlign = TextAlign.Center
                            )
                            GlassCard(
                                shape = RoundedCornerShape(14.dp),
                                selected = true,
                                modifier = Modifier.clickable { showUnlockDialog = true }
                            ) {
                                Text(
                                    text = str.unlockArchive,
                                    fontWeight = FontWeight.Bold,
                                    color = p.accent,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
                vm.archiveInspectError != null -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Text(
                            text = vm.archiveInspectError ?: str.zipEmptyOrUnsupported,
                            color = p.muted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                vm.zipEntries.isEmpty() -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.weight(1f).fillMaxWidth()) {
                        Text(str.zipEmptyOrUnsupported, color = p.muted, textAlign = TextAlign.Center)
                    }
                }
                else -> {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        items(vm.zipEntries, key = { it.name }) { entry ->
                            val isSelected = entry.name in selectedEntries
                            GlassCard(
                                shape = RoundedCornerShape(18.dp),
                                selected = isSelected,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedEntries = if (isSelected) {
                                            selectedEntries - entry.name
                                        } else {
                                            selectedEntries + entry.name
                                        }
                                    }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isSelected) BrokenIcons.Check else if (entry.isDir) BrokenIcons.Folder else BrokenIcons.Archive,
                                        contentDescription = null,
                                        tint = p.accent
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(entry.name, fontWeight = FontWeight.SemiBold, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        val detail = when {
                                            entry.isDir -> str.folderLabel
                                            entry.compressedSize >= 0L && entry.compressedSize != entry.size ->
                                                "${formatBytes(entry.size)} -> ${formatBytes(entry.compressedSize)}"
                                            else -> formatBytes(entry.size)
                                        }
                                        Text(detail, fontSize = 12.sp, color = p.muted)
                                    }
                                    if (entry.isEncrypted) {
                                        Icon(
                                            imageVector = BrokenIcons.Lock,
                                            contentDescription = null,
                                            tint = p.muted,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            val selectionFilter = selectedEntries.ifEmpty { null }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            val chosen = selectionFilter
                            selectedEntries = emptySet()
                            if (chosen == null) vm.popOverlay()
                            vm.extractArchive(item, extractHere = true, selectedEntryNames = chosen)
                        }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 13.dp)
                    ) {
                        Text(
                            text = if (selectionFilter != null) str.extractSelectedHere else str.extractHere,
                            fontWeight = FontWeight.Bold,
                            color = p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    selected = true,
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            val chosen = selectionFilter
                            selectedEntries = emptySet()
                            if (chosen == null) vm.popOverlay()
                            vm.extractArchive(item, extractHere = false, selectedEntryNames = chosen)
                        }
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 13.dp)
                    ) {
                        Text(
                            text = str.extractTo(
                                if (vm.settings.extractInExtractedFolder &&
                                    !vm.settings.extractDest.trimEnd('/').endsWith("Extracted", ignoreCase = true)
                                ) {
                                    "${vm.settings.extractDest.trimEnd('/')}/Extracted"
                                } else {
                                    vm.settings.extractDest
                                }
                            ),
                            fontWeight = FontWeight.Bold,
                            color = p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

    }
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImagePreviewOverlayScreen(
    item: FileItem,
    siblings: List<FileItem> = emptyList(),
    vm: GlimpseViewModel
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val photos = remember(item.fullRelativePath, siblings) {
        val list = siblings.distinctBy { it.fullRelativePath }
        if (list.any { it.fullRelativePath == item.fullRelativePath }) {
            list
        } else {
            listOf(item)
        }
    }
    val initialIndex = remember(item.fullRelativePath, photos) {
        photos.indexOfFirst { it.fullRelativePath == item.fullRelativePath }.coerceAtLeast(0)
    }
    val pagerState = rememberPagerState(initialPage = initialIndex, pageCount = { photos.size })
    var currentPageScale by remember { mutableFloatStateOf(1f) }
    val currentItem = photos.getOrElse(pagerState.currentPage) { item }
    val imageBackdrop = rememberLiquidBackdropState()

    LaunchedEffect(pagerState.currentPage) {
        currentPageScale = 1f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // HorizontalPager lets users swipe left/right between photos at 1x zoom,
        // and yields automatically to panning when zoomed in.
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = currentPageScale <= 1.02f,
            beyondBoundsPageCount = 1,
            key = { idx -> photos[idx].fullRelativePath },
            modifier = Modifier
                .fillMaxSize()
                .captureLiquidBackdrop(imageBackdrop)
        ) { page ->
            val pageItem = photos[page]
            var bitmap by remember(pageItem.fullRelativePath, pageItem.modifiedMs, vm.imageEditRevision) { mutableStateOf<Bitmap?>(null) }
            var isLoading by remember(pageItem.fullRelativePath, pageItem.modifiedMs, vm.imageEditRevision) { mutableStateOf(true) }
            var scale by remember(pageItem.fullRelativePath) { mutableFloatStateOf(1f) }
            var offset by remember(pageItem.fullRelativePath) { mutableStateOf(Offset.Zero) }

            LaunchedEffect(pageItem.fullRelativePath, pageItem.modifiedMs, vm.imageEditRevision) {
                isLoading = true
                bitmap = vm.getFullImage(pageItem)
                isLoading = false
            }

            LaunchedEffect(pagerState.currentPage) {
                if (pagerState.currentPage != page && scale != 1f) {
                    scale = 1f
                    offset = Offset.Zero
                }
            }

            val transformState = rememberTransformableState { zoomChange, panChange, _ ->
                val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                scale = nextScale
                if (pagerState.currentPage == page) {
                    currentPageScale = nextScale
                }
                offset = if (nextScale > 1.01f) {
                    offset + panChange
                } else {
                    Offset.Zero
                }
            }

            val currentBmp = bitmap
            when {
                isLoading -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text(str.loadingImage, color = Color(0xB3FFFFFF), fontSize = 14.sp)
                    }
                }
                currentBmp == null || currentBmp.isRecycled -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text(str.unableToLoadImage, color = Color(0xB3FFFFFF), fontSize = 14.sp)
                    }
                }
                else -> {
                    Image(
                        bitmap = currentBmp.asImageBitmap(),
                        contentDescription = pageItem.displayName(p.showFileExtensions),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(pageItem.fullRelativePath) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (scale > 1.05f) {
                                            scale = 1f
                                            offset = Offset.Zero
                                            currentPageScale = 1f
                                        } else {
                                            scale = 2.5f
                                            currentPageScale = 2.5f
                                        }
                                    }
                                )
                            }
                            .transformable(
                                state = transformState,
                                canPan = { scale > 1.02f }
                            )
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            }
                    )
                }
            }
        }

        // Liquid glass header overlays: Back button, File name, and photo counter pill
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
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
                        contentDescription = str.back,
                        tint = Color.White,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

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
                        text = currentItem.displayName(p.showFileExtensions),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (currentItem.ext in EDITABLE_IMAGE_EXTS) {
                DarkViewerLiquidGlassSurface(
                    shape = CircleShape,
                    backdrop = imageBackdrop,
                    blurDp = 6f,
                    tintTop = Color(0x460D121E),
                    tintBottom = Color(0x66080B12),
                    modifier = Modifier
                        .size(46.dp)
                        .clickable { vm.openOverlay(OverlayScreen.PhotoEditor(currentItem)) }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = BrokenIcons.Edit,
                            contentDescription = str.editImage,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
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
    val str = LocalAppStrings.current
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
                text = str.appFont,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = p.ink
            )
            Text(
                text = str.appFontSheetDesc,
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
                            text = str.appFontSample,
                            fontSize = 12.sp,
                            fontFamily = previewFamily,
                            color = p.muted
                        )
                    }
                    if (selected) {
                        Icon(
                            imageVector = BrokenIcons.Check,
                            contentDescription = str.selectedLabel,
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
                            text = customFontName ?: str.customFontFallback,
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            fontFamily = customFamily,
                            color = if (selected) p.accent else p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = str.importedTtfSample,
                            fontSize = 12.sp,
                            fontFamily = customFamily,
                            color = p.muted
                        )
                    }
                    if (selected) {
                        Icon(
                            imageVector = BrokenIcons.Check,
                            contentDescription = str.selectedLabel,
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
                            contentDescription = str.removeCustomFontDesc,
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
                        text = if (hasCustomFont) str.replaceTtfFont else str.importTtfFont,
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

@Composable
private fun AppLanguageBottomSheet(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current

    FrostedGlassBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = str.appLanguage,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = p.ink
            )
            Text(
                text = str.appLanguageSheetDesc,
                fontSize = 12.sp,
                color = p.muted,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            AppLanguage.entries.forEach { lang ->
                val selected = currentLanguage == lang
                val badge = when (lang) {
                    AppLanguage.English -> "EN"
                    AppLanguage.Hindi -> "हि"
                    AppLanguage.Spanish -> "ES"
                    AppLanguage.French -> "FR"
                    AppLanguage.German -> "DE"
                    AppLanguage.Portuguese -> "PT"
                }
                val primaryLabel = lang.nativeLabel
                val secondaryLabel = str.languageEnglishOrLocalizedName(lang)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (selected) p.accentSoft else Color(0x1C808080))
                        .border(
                            width = if (selected) 1.2.dp else 1.dp,
                            color = if (selected) p.accent else p.cardBorder,
                            shape = RoundedCornerShape(15.dp)
                        )
                        .clickable { onSelectLanguage(lang) }
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(if (selected) p.accent.copy(alpha = 0.22f) else Color(0x24808080))
                    ) {
                        Text(
                            text = badge,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) p.accent else p.ink
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = primaryLabel,
                            fontSize = 15.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                            color = if (selected) p.accent else p.ink
                        )
                        if (secondaryLabel != primaryLabel) {
                            Text(
                                text = secondaryLabel,
                                fontSize = 12.sp,
                                color = p.muted
                            )
                        }
                    }
                    if (selected) {
                        Icon(
                            imageVector = BrokenIcons.Check,
                            contentDescription = str.selectedLabel,
                            tint = p.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}

private data class AppIconVisualPalette(
    val bgColors: List<Color>,
    val fgStart: Color,
    val fgEnd: Color,
    val stroke: Color,
    val flap: Color
)

private fun appIconVisualPalette(variant: AppIconVariant): AppIconVisualPalette = when (variant) {
    AppIconVariant.Default -> AppIconVisualPalette(
        bgColors = listOf(Color(0xFF0E1F4A), Color(0xFF251A5E), Color(0xFF07404A)),
        fgStart = Color(0x8838BDF8),
        fgEnd = Color(0x55818CF8),
        stroke = Color(0xCCFFFFFF),
        flap = Color(0x33FFFFFF)
    )
    AppIconVariant.Frosted -> AppIconVisualPalette(
        bgColors = listOf(Color(0xFFF0F7FF), Color(0xFFD6EBFF), Color(0xFFE2DAFF)),
        fgStart = Color(0xAA0EA5E9),
        fgEnd = Color(0x886366F1),
        stroke = Color(0xE6FFFFFF),
        flap = Color(0x55FFFFFF)
    )
    AppIconVariant.Sunset -> AppIconVisualPalette(
        bgColors = listOf(Color(0xFF3B0A3E), Color(0xFF7A1C4B), Color(0xFFB43F2C)),
        fgStart = Color(0x99FB923C),
        fgEnd = Color(0x66F43F5E),
        stroke = Color(0xDDFDF4FF),
        flap = Color(0x38FFFFFF)
    )
    AppIconVariant.Emerald -> AppIconVisualPalette(
        bgColors = listOf(Color(0xFF042F2E), Color(0xFF064E3B), Color(0xFF0F3B5C)),
        fgStart = Color(0x8834D399),
        fgEnd = Color(0x552DD4BF),
        stroke = Color(0xCCECFEFF),
        flap = Color(0x33FFFFFF)
    )
    AppIconVariant.Mono -> AppIconVisualPalette(
        bgColors = listOf(Color(0xFF060608), Color(0xFF16181F), Color(0xFF060608)),
        fgStart = Color(0x55E2E8F0),
        fgEnd = Color(0x2294A3B8),
        stroke = Color(0xE6FFFFFF),
        flap = Color(0x2EFFFFFF)
    )
}

@Composable
private fun AppIconPreviewBadge(
    variant: AppIconVariant,
    size: Dp,
    modifier: Modifier = Modifier
) {
    val spec = remember(variant) { appIconVisualPalette(variant) }
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .border(0.8.dp, Color.White.copy(alpha = 0.25f), shape)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            fun sx(v: Float): Float = ((v - 18f) / 72f) * w
            fun sy(v: Float): Float = ((v - 18f) / 72f) * h

            drawRect(
                brush = Brush.linearGradient(
                    colors = spec.bgColors,
                    start = Offset.Zero,
                    end = Offset(w, h)
                )
            )

            val outer = Path().apply {
                moveTo(sx(30f), sy(38f))
                cubicTo(sx(30f), sy(34.7f), sx(32.7f), sy(32f), sx(36f), sy(32f))
                lineTo(sx(48f), sy(32f))
                lineTo(sx(53f), sy(37f))
                lineTo(sx(72f), sy(37f))
                cubicTo(sx(75.3f), sy(37f), sx(78f), sy(39.7f), sx(78f), sy(43f))
                lineTo(sx(78f), sy(70f))
                cubicTo(sx(78f), sy(73.3f), sx(75.3f), sy(76f), sx(72f), sy(76f))
                lineTo(sx(36f), sy(76f))
                cubicTo(sx(32.7f), sy(76f), sx(30f), sy(73.3f), sx(30f), sy(70f))
                close()
            }
            drawPath(
                path = outer,
                brush = Brush.linearGradient(
                    colors = listOf(spec.fgStart, spec.fgEnd),
                    start = Offset(sx(30f), sy(32f)),
                    end = Offset(sx(78f), sy(76f))
                )
            )
            drawPath(
                path = outer,
                color = spec.stroke,
                style = Stroke(width = (w * 2.2f / 72f).coerceAtLeast(1.2f))
            )

            val flap = Path().apply {
                moveTo(sx(34f), sy(46f))
                lineTo(sx(74f), sy(46f))
                cubicTo(sx(76.2f), sy(46f), sx(78f), sy(47.8f), sx(78f), sy(50f))
                lineTo(sx(78f), sy(70f))
                cubicTo(sx(78f), sy(73.3f), sx(75.3f), sy(76f), sx(72f), sy(76f))
                lineTo(sx(36f), sy(76f))
                cubicTo(sx(32.7f), sy(76f), sx(30f), sy(73.3f), sx(30f), sy(70f))
                lineTo(sx(30f), sy(50f))
                cubicTo(sx(30f), sy(47.8f), sx(31.8f), sy(46f), sx(34f), sy(46f))
                close()
            }
            drawPath(path = flap, color = spec.flap)
        }
    }
}

@Composable
private fun AppIconBottomSheet(
    currentIcon: AppIconVariant,
    onSelectIcon: (AppIconVariant) -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current

    FrostedGlassBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
        ) {
            Text(
                text = str.appIconTitle,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = p.ink
            )
            Text(
                text = str.appIconSheetDesc,
                fontSize = 12.sp,
                color = p.muted,
                modifier = Modifier.padding(bottom = 4.dp)
            )

            AppIconVariant.entries.forEach { variant ->
                val selected = currentIcon == variant
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(15.dp))
                        .background(if (selected) p.accentSoft else Color(0x1C808080))
                        .border(
                            width = if (selected) 1.2.dp else 1.dp,
                            color = if (selected) p.accent else p.cardBorder,
                            shape = RoundedCornerShape(15.dp)
                        )
                        .clickable { onSelectIcon(variant) }
                        .padding(horizontal = 14.dp, vertical = 11.dp)
                ) {
                    AppIconPreviewBadge(variant = variant, size = 44.dp)
                    Text(
                        text = str.appIconLabel(variant),
                        fontSize = 15.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) p.accent else p.ink,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected) {
                        Icon(
                            imageVector = BrokenIcons.Check,
                            contentDescription = str.selectedLabel,
                            tint = p.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
