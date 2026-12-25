package com.glimpse.files.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glimpse.files.data.AppManagerSort
import com.glimpse.files.data.InstalledAppItem
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun AppManagerOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = User Installed, 1 = System Packages
    var query by remember { mutableStateOf("") }
    var sortMode by remember { mutableStateOf(AppManagerSort.Size) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectedApp by remember { mutableStateOf<InstalledAppItem?>(null) }

    LaunchedEffect(vm.appManagerRevision) {
        vm.loadInstalledApps(force = vm.appManagerRevision > 0)
    }

    val refreshSpin = remember { Animatable(0f) }
    LaunchedEffect(vm.isLoadingInstalledApps) {
        if (vm.isLoadingInstalledApps) {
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

    val filteredApps = remember(vm.installedApps, selectedTab, query, sortMode) {
        val trimmed = query.trim().lowercase()
        val tabFiltered = vm.installedApps.filter { app ->
            if (selectedTab == 0) !app.isSystem else app.isSystem
        }
        val searched = if (trimmed.isEmpty()) {
            tabFiltered
        } else {
            tabFiltered.filter { app ->
                app.label.lowercase().contains(trimmed) ||
                    app.packageName.lowercase().contains(trimmed)
            }
        }
        when (sortMode) {
            AppManagerSort.Size -> searched.sortedWith(
                compareByDescending<InstalledAppItem> { it.totalBytes }
                    .thenBy { it.label.lowercase() }
            )
            AppManagerSort.Alphabetical -> searched.sortedBy { it.label.lowercase() }
            AppManagerSort.NewestInstalled -> searched.sortedWith(
                compareByDescending<InstalledAppItem> { it.installedMs }
                    .thenBy { it.label.lowercase() }
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Header: Circular back | "App Manager" | Circular refresh
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            GlassCircleButton(
                icon = BrokenIcons.ArrowBack,
                contentDescription = str.back,
                onClick = { vm.popOverlay() }
            )
            Text(
                text = str.appManagerTitle,
                fontSize = (20f * m.fontScale).sp,
                fontWeight = FontWeight.Bold,
                color = p.ink,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            GlassCircleButton(
                icon = BrokenIcons.Refresh,
                contentDescription = str.refreshStorageDesc,
                iconRotation = refreshSpin.value,
                onClick = { vm.loadInstalledApps(force = true) }
            )
        }

        // 2-Tab category switcher at top (User Installed | System Packages)
        Column(modifier = Modifier.fillMaxWidth()) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                val tabWidth = maxWidth / 2f
                val indicatorOffset by animateDpAsState(
                    targetValue = tabWidth * selectedTab,
                    animationSpec = spring(dampingRatio = 0.72f, stiffness = 480f),
                    label = "appMgrTabIndicator"
                )
                Column {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        listOf(str.appManagerUserTab, str.appManagerSystemTab).forEachIndexed { idx, label ->
                            val isSelected = selectedTab == idx
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selectedTab = idx }
                                    .padding(vertical = 12.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = (14f * m.fontScale).sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) p.ink else p.muted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .offset(x = indicatorOffset)
                            .width(tabWidth)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(p.accent)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.8.dp)
                    .background(if (p.isDark) Color(0x24FFFFFF) else Color(0x18000000))
            )
        }

        Spacer(Modifier.height(14.dp))

        // Search bar + Filter/Sort button
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            GlassCard(
                shape = RoundedCornerShape(18.dp),
                highDetailDispersion = false,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 14.dp)
                ) {
                    Icon(
                        imageVector = BrokenIcons.Search,
                        contentDescription = null,
                        tint = p.muted,
                        modifier = Modifier.size(19.dp)
                    )
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier.weight(1f)
                    ) {
                        if (query.isEmpty()) {
                            Text(
                                text = str.appManagerSearchHint,
                                color = p.muted,
                                fontSize = (14f * m.fontScale).sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            cursorBrush = SolidColor(p.accent),
                            textStyle = TextStyle(
                                color = p.ink,
                                fontSize = (14f * m.fontScale).sp,
                                fontWeight = FontWeight.Medium
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = str.cancel,
                            tint = p.muted,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { query = "" }
                        )
                    }
                }
            }

            Box {
                GlassCard(
                    shape = RoundedCornerShape(16.dp),
                    highDetailDispersion = false,
                    modifier = Modifier
                        .size(50.dp)
                        .clickable { showSortMenu = true }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Rounded.FilterList,
                            contentDescription = str.appManagerSortTitle,
                            tint = p.ink,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { showSortMenu = false },
                    modifier = Modifier.background(if (p.isDark) Color(0xFF1A1E28) else Color(0xFFF6F8FC))
                ) {
                    listOf(
                        AppManagerSort.Size to str.appManagerSortSize,
                        AppManagerSort.Alphabetical to str.appManagerSortName,
                        AppManagerSort.NewestInstalled to str.appManagerSortNewest
                    ).forEach { (mode, label) ->
                        val selected = sortMode == mode
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = label,
                                    color = if (selected) p.accent else p.ink,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            trailingIcon = if (selected) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = p.accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else null,
                            onClick = {
                                sortMode = mode
                                showSortMenu = false
                            }
                        )
                    }
                }
            }
        }

        // Inline Usage Access chip when restricted storage permission isn't granted
        AnimatedVisibility(
            visible = !vm.hasUsageStatsAccess,
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(140))
        ) {
            GlassCard(
                shape = RoundedCornerShape(16.dp),
                highDetailDispersion = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .clickable {
                        try {
                            ctx.startActivity(
                                Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                                    data = Uri.parse("package:${ctx.packageName}")
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        } catch (_: Exception) {
                            try {
                                ctx.startActivity(
                                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                )
                            } catch (_: Exception) {
                                vm.showToast(str.toastSettingsUnavailable)
                            }
                        }
                    }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = p.accent,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = str.appManagerUsageAccessChip,
                        fontSize = (12.5f * m.fontScale).sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.ink,
                        maxLines = 2,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = p.muted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }

        if (vm.hasUsageStatsAccess) {
            Spacer(Modifier.height(12.dp))
        }

        // Main list
        when {
            vm.isLoadingInstalledApps && vm.installedApps.isEmpty() -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = p.accent, modifier = Modifier.size(32.dp))
                        Text(
                            text = str.appManagerLoading,
                            color = p.muted,
                            fontSize = (13.5f * m.fontScale).sp
                        )
                    }
                }
            }
            filteredApps.isEmpty() -> {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    Text(
                        text = str.appManagerEmpty,
                        color = p.muted,
                        fontSize = (14f * m.fontScale).sp
                    )
                }
            }
            else -> {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 2.dp,
                        bottom = 28.dp
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    items(filteredApps, key = { it.packageName }) { app ->
                        AppManagerRowCard(
                            app = app,
                            vm = vm,
                            onClick = { selectedApp = app }
                        )
                    }
                }
            }
        }
    }

    selectedApp?.let { app ->
        AppManagerActionSheet(
            app = app,
            vm = vm,
            onDismiss = { selectedApp = null },
            onLaunch = {
                selectedApp = null
                launchInstalledApp(ctx, app.packageName) {
                    vm.showToast(str.appManagerCannotLaunch)
                }
            },
            onOpenAppInfo = {
                selectedApp = null
                openAndroidAppInfo(ctx, app.packageName) {
                    vm.showToast(str.toastSettingsUnavailable)
                }
            },
            onShareApk = {
                selectedApp = null
                scope.launch {
                    vm.shareInstalledAppApk(app)
                }
            },
            onUninstall = {
                selectedApp = null
                requestUninstallApp(ctx, app.packageName) {
                    vm.showToast(str.toastSettingsUnavailable)
                }
            }
        )
    }
}

@Composable
private fun AppManagerRowCard(
    app: InstalledAppItem,
    vm: GlimpseViewModel,
    onClick: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current

    GlassCard(
        shape = RoundedCornerShape(20.dp),
        highDetailDispersion = false,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 13.dp)
        ) {
            AppIconTile(
                packageName = app.packageName,
                vm = vm,
                sizeDp = 48f
            )

            Column(
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = app.label,
                    fontSize = (15f * m.fontScale).sp,
                    fontWeight = FontWeight.Bold,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val verPart = if (app.versionName.isNotBlank()) " • v${app.versionName}" else ""
                Text(
                    text = "${app.packageName}$verPart",
                    fontSize = (12f * m.fontScale).sp,
                    color = p.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Text(
                text = formatBytes(app.totalBytes),
                fontSize = (13.5f * m.fontScale).sp,
                fontWeight = FontWeight.SemiBold,
                color = p.ink,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun AppIconTile(
    packageName: String,
    vm: GlimpseViewModel,
    sizeDp: Float
) {
    val p = LocalGlimpsePalette.current
    var iconBmp by remember(packageName) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(packageName) {
        iconBmp = vm.loadAppIconBitmap(packageName)
    }

    val shape = RoundedCornerShape((sizeDp * 0.27f).dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(shape)
            .background(if (p.isDark) Color(0x28FFFFFF) else Color(0x16000000))
    ) {
        val bmp = iconBmp
        if (bmp != null && !bmp.isRecycled) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = BrokenIcons.Android,
                contentDescription = null,
                tint = p.muted,
                modifier = Modifier.size((sizeDp * 0.52f).dp)
            )
        }
    }
}

@Composable
private fun AppManagerActionSheet(
    app: InstalledAppItem,
    vm: GlimpseViewModel,
    onDismiss: () -> Unit,
    onLaunch: () -> Unit,
    onOpenAppInfo: () -> Unit,
    onShareApk: () -> Unit,
    onUninstall: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val installedDate = remember(app.installedMs) {
        if (app.installedMs > 0L) {
            runCatching {
                DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(app.installedMs))
            }.getOrDefault("—")
        } else "—"
    }
    val showUninstall = !app.isSystem || app.isUpdatedSystem

    FrostedGlassBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            // Header matching reference screenshot #3
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                AppIconTile(
                    packageName = app.packageName,
                    vm = vm,
                    sizeDp = 56f
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = app.label,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val verPart = if (app.versionName.isNotBlank()) " • v${app.versionName}" else ""
                    Text(
                        text = "${app.packageName}$verPart",
                        fontSize = 12.sp,
                        color = p.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = str.appManagerMetaLine(formatBytes(app.totalBytes), installedDate),
                        fontSize = 12.sp,
                        color = p.ink.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            // 1. Launch Application
            if (app.canLaunch) {
                AppSheetActionRow(
                    icon = Icons.Rounded.PlayArrow,
                    label = str.appManagerLaunch,
                    badgeBg = if (p.isDark) Color(0xFF282B33) else Color(0x18000000),
                    iconTint = if (p.isDark) Color(0xFFDDE2EE) else p.ink,
                    onClick = onLaunch
                )
            }

            // 2. App Info (opens Android's app details settings)
            AppSheetActionRow(
                icon = Icons.Rounded.Tune,
                label = str.appManagerAppInfo,
                badgeBg = Color(0x2B2F80ED),
                iconTint = Color(0xFF4C9AFF),
                onClick = onOpenAppInfo
            )

            // 3. Share APK File
            if (!app.sourceDir.isNullOrBlank()) {
                AppSheetActionRow(
                    icon = Icons.Rounded.Share,
                    label = str.appManagerShareApk,
                    badgeBg = Color(0x2B10B981),
                    iconTint = Color(0xFF34D399),
                    onClick = onShareApk
                )
            }

            // 4. Uninstall Application (hidden on pure system packages)
            if (showUninstall) {
                AppSheetActionRow(
                    icon = Icons.Rounded.DeleteOutline,
                    label = str.appManagerUninstall,
                    badgeBg = Color(0x2BE5484D),
                    iconTint = Color(0xFFFF6B6F),
                    onClick = onUninstall
                )
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun AppSheetActionRow(
    icon: ImageVector,
    label: String,
    badgeBg: Color,
    iconTint: Color,
    onClick: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(badgeBg)
                .border(0.7.dp, iconTint.copy(alpha = 0.25f), CircleShape)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(21.dp)
            )
        }
        Text(
            text = label,
            fontSize = 15.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = p.ink,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = p.muted,
            modifier = Modifier.size(20.dp)
        )
    }
}

private fun launchInstalledApp(ctx: Context, packageName: String, onError: () -> Unit) {
    try {
        val intent = ctx.packageManager.getLaunchIntentForPackage(packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(intent)
        } else {
            onError()
        }
    } catch (_: Exception) {
        onError()
    }
}

private fun openAndroidAppInfo(ctx: Context, packageName: String, onError: () -> Unit) {
    try {
        ctx.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    } catch (_: Exception) {
        onError()
    }
}

private fun requestUninstallApp(ctx: Context, packageName: String, onError: () -> Unit) {
    try {
        ctx.startActivity(
            Intent(Intent.ACTION_DELETE).apply {
                data = Uri.parse("package:$packageName")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    } catch (_: Exception) {
        onError()
    }
}
