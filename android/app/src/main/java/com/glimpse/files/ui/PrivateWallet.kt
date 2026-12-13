package com.glimpse.files.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.glimpse.files.data.FileItem
import com.glimpse.files.data.WalletItem
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PrivateWalletOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    var showAddPicker by remember { mutableStateOf(false) }
    var actionWalletItem by remember { mutableStateOf<WalletItem?>(null) }
    var isSearchOpen by remember { mutableStateOf(false) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            delay(80L)
            try { searchFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    val filteredItems = remember(vm.walletItems, vm.walletSearchQuery) {
        val q = vm.walletSearchQuery.trim()
        if (q.isEmpty()) vm.walletItems
        else vm.walletItems.filter { it.name.contains(q, ignoreCase = true) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LiquidWallpaper()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            // Top bar: Back + Title / Wallet Search + Search toggle + Add button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                GlassCircleButton(
                    icon = BrokenIcons.ArrowBack,
                    contentDescription = str.back,
                    onClick = {
                        if (isSearchOpen) {
                            isSearchOpen = false
                            vm.walletSearchQuery = ""
                        } else {
                            vm.popOverlay()
                        }
                    }
                )

                if (isSearchOpen) {
                    GlassCard(
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp)
                        ) {
                            Icon(
                                imageVector = BrokenIcons.Search,
                                contentDescription = null,
                                tint = p.accent,
                                modifier = Modifier.size(18.dp)
                            )
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier.weight(1f)
                            ) {
                                if (vm.walletSearchQuery.isEmpty()) {
                                    Text(
                                        text = str.searchInWallet,
                                        color = p.muted,
                                        fontSize = 14.sp,
                                        maxLines = 1
                                    )
                                }
                                BasicTextField(
                                    value = vm.walletSearchQuery,
                                    onValueChange = { vm.walletSearchQuery = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = p.ink,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    cursorBrush = SolidColor(p.accent),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(searchFocusRequester)
                                )
                            }
                            Icon(
                                imageVector = BrokenIcons.Close,
                                contentDescription = str.clearSearchDesc,
                                tint = p.muted,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable {
                                        if (vm.walletSearchQuery.isNotEmpty()) {
                                            vm.walletSearchQuery = ""
                                        } else {
                                            isSearchOpen = false
                                        }
                                    }
                            )
                        }
                    }
                } else {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = str.privateWallet,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val count = vm.walletItems.size
                        Text(
                            text = if (count == 0) str.walletEmptyCompact else str.hiddenFilesCount(count),
                            fontSize = 12.sp,
                            color = p.muted,
                            maxLines = 1
                        )
                    }

                    GlassCircleButton(
                        icon = BrokenIcons.Search,
                        contentDescription = str.searchWalletDesc,
                        onClick = { isSearchOpen = true }
                    )
                    GlassCircleButton(
                        icon = BrokenIcons.Add,
                        contentDescription = str.addFilesWalletDesc,
                        tint = p.accent,
                        onClick = { showAddPicker = true }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            when {
                vm.isWalletLoading -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text(str.unlockingVault, color = p.muted, fontSize = 14.sp)
                    }
                }

                vm.walletItems.isEmpty() -> {
                    // Initial empty state with prominent Add Files button
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                    ) {
                        GlassCard(shape = RoundedCornerShape(26.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 28.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(62.dp)
                                        .clip(CircleShape)
                                        .background(p.accentSoft)
                                        .border(1.dp, p.accent, CircleShape)
                                ) {
                                    Icon(
                                        imageVector = BrokenIcons.Lock,
                                        contentDescription = null,
                                        tint = p.accent,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Text(
                                    text = str.walletEmptyTitle,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.ink,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = str.walletEmptyDesc,
                                    fontSize = 13.sp,
                                    color = p.muted,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(p.accentSoft)
                                        .border(1.2.dp, p.accent, RoundedCornerShape(16.dp))
                                        .clickable { showAddPicker = true }
                                        .padding(vertical = 13.dp)
                                ) {
                                    Icon(
                                        imageVector = BrokenIcons.Add,
                                        contentDescription = null,
                                        tint = p.accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = str.addFiles,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = p.accent
                                    )
                                }
                            }
                        }
                    }
                }

                filteredItems.isEmpty() -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text(
                            text = str.noMatchingWalletFiles,
                            color = p.muted,
                            fontSize = 14.sp
                        )
                    }
                }

                else -> {
                    val walletListState = rememberLazyListState()
                    BindLiquidBackdropScroll(walletListState)
                    LazyColumn(
                        state = walletListState,
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                        contentPadding = PaddingValues(bottom = 28.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filteredItems, key = { it.id }) { wItem ->
                            val previewItem = remember(wItem.id, wItem.addedAtMs) {
                                wItem.toFileItem(vm.repo.getWalletFile(wItem.id))
                            }
                            GlassCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { vm.openWalletItem(wItem) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp)
                                ) {
                                    FileThumbnailBadge(
                                        item = previewItem,
                                        vm = vm,
                                        modifier = Modifier.size(44.dp),
                                        cornerRadius = 14.dp,
                                        iconSize = 23.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = previewItem.displayName(p.showFileExtensions),
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = p.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${formatBytes(wItem.size)}, ${str.relativeTime(wItem.addedAtMs)}",
                                            fontSize = 12.sp,
                                            color = p.muted,
                                            maxLines = 1
                                        )
                                    }
                                    IconButton(
                                        onClick = { actionWalletItem = wItem },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = BrokenIcons.MoreHoriz,
                                            contentDescription = str.walletItemOptionsDesc,
                                            tint = p.muted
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

    if (showAddPicker) {
        WalletAddFilesSheet(
            vm = vm,
            onDismiss = { showAddPicker = false }
        )
    }

    actionWalletItem?.let { target ->
        WalletItemActionSheet(
            item = target,
            vm = vm,
            onDismiss = { actionWalletItem = null }
        )
    }
}

@Composable
private fun WalletItemActionSheet(
    item: WalletItem,
    vm: GlimpseViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val fileItem = remember(item.id) { item.toFileItem(vm.repo.getWalletFile(item.id)) }
    val origFolder = item.originalRelPath.ifEmpty { "Download" }

    FrostedGlassBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Column {
                Text(
                    text = item.name,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${formatBytes(item.size)} · ${str.fromLoc(origFolder)}",
                    fontSize = 12.sp,
                    color = p.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                WalletActionTile(
                    icon = BrokenIcons.Restore,
                    label = str.moveOut,
                    tint = p.accent,
                    modifier = Modifier.weight(1f)
                ) {
                    onDismiss()
                    vm.restoreWalletItem(item)
                }
                WalletActionTile(
                    icon = BrokenIcons.OpenInNew,
                    label = str.openWith,
                    tint = p.ink,
                    modifier = Modifier.weight(1f)
                ) {
                    onDismiss()
                    vm.openFileWith(fileItem)
                }
                WalletActionTile(
                    icon = BrokenIcons.Share,
                    label = str.share,
                    tint = p.ink,
                    modifier = Modifier.weight(1f)
                ) {
                    onDismiss()
                    vm.shareItems(listOf(fileItem))
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x22E5484D))
                    .border(1.dp, Color(0x66E5484D), RoundedCornerShape(16.dp))
                    .clickable {
                        onDismiss()
                        vm.deleteWalletItem(item)
                    }
                    .padding(vertical = 12.dp)
            ) {
                Text(
                    text = str.deletePermanently,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFFE5484D)
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun WalletActionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    GlassCard(
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.clickable(onClick = onClick)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 13.dp, horizontal = 4.dp)
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(21.dp))
            Text(text = label, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = tint, maxLines = 1)
        }
    }
}

@Composable
private fun WalletAddFilesSheet(
    vm: GlimpseViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val str = LocalAppStrings.current
    var pickerPath by remember { mutableStateOf<List<String>>(emptyList()) }
    var entries by remember { mutableStateOf<List<FileItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var removeOriginals by remember { mutableStateOf(true) }
    val picked = remember { mutableStateMapOf<String, FileItem>() }

    LaunchedEffect(pickerPath) {
        isLoading = true
        val raw = vm.repo.listDirectory(pickerPath, showHidden = false, useShizuku = false)
        entries = vm.sortFiles(raw, vm.settings.sortMode)
        isLoading = false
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
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = str.addFilesToWalletTitle,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink
                    )
                    Text(
                        text = pickerPath.joinToString("/").ifEmpty { str.internalStorage },
                        fontSize = 12.sp,
                        color = p.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (picked.isNotEmpty()) {
                    Text(
                        text = str.selectedCount(picked.size),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.accent
                    )
                }
            }

            if (pickerPath.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x22808080))
                        .clickable { pickerPath = pickerPath.dropLast(1) }
                        .padding(horizontal = 12.dp, vertical = 9.dp)
                ) {
                    Text(
                        text = str.backTo(pickerPath.dropLast(1).lastOrNull() ?: str.internalStorage),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.accent
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((m.screenHeightDp * 0.44f).dp)
            ) {
                when {
                    isLoading -> {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text(str.loading, color = p.muted, fontSize = 13.sp)
                        }
                    }
                    entries.isEmpty() -> {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text(str.emptyFolder, color = p.muted, fontSize = 13.sp)
                        }
                    }
                    else -> {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(7.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(entries, key = { it.fullRelativePath }) { item ->
                                val isChecked = picked.containsKey(item.fullRelativePath)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(if (isChecked) p.accentSoft else Color(0x1A808080))
                                        .border(
                                            width = if (isChecked) 1.2.dp else 0.dp,
                                            color = if (isChecked) p.accent else Color.Transparent,
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable {
                                            if (item.isDir) {
                                                pickerPath = item.pathSegments + item.name
                                            } else {
                                                val k = item.fullRelativePath
                                                if (picked.containsKey(k)) picked.remove(k)
                                                else picked[k] = item
                                            }
                                        }
                                        .padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    FileThumbnailBadge(
                                        item = item,
                                        vm = vm,
                                        modifier = Modifier.size(38.dp),
                                        cornerRadius = 11.dp,
                                        iconSize = 20.dp
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            fontSize = 13.5.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = p.ink,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (item.isDir) str.itemsCount(item.itemCount) else formatBytes(item.size),
                                            fontSize = 11.5.sp,
                                            color = p.muted,
                                            maxLines = 1
                                        )
                                    }
                                    if (item.isDir) {
                                        Icon(
                                            imageVector = BrokenIcons.ChevronRight,
                                            contentDescription = null,
                                            tint = p.muted,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    } else {
                                        SelectionCircle(checked = isChecked)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Mode chip: Move (hide original) vs Copy
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x1E808080))
                    .clickable { removeOriginals = !removeOriginals }
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                SelectionCircle(checked = removeOriginals)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = str.moveOutPublic,
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.ink
                    )
                    Text(
                        text = if (removeOriginals) str.moveOutPublicOnSub else str.moveOutPublicOffSub,
                        fontSize = 11.sp,
                        color = p.muted
                    )
                }
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (picked.isNotEmpty()) p.accentSoft else Color(0x20808080))
                    .border(
                        width = 1.2.dp,
                        color = if (picked.isNotEmpty()) p.accent else Color.Transparent,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clickable(enabled = picked.isNotEmpty()) {
                        val toAdd = picked.values.toList()
                        onDismiss()
                        vm.addFilesToWallet(toAdd, removeOriginals = removeOriginals)
                    }
                    .padding(vertical = 13.dp)
            ) {
                Text(
                    text = if (picked.isEmpty()) str.selectFilesToAdd
                    else str.addToWalletLabel(removeOriginals, picked.size),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (picked.isNotEmpty()) p.accent else p.muted
                )
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
fun WalletPasskeySetupDialog(
    isChanging: Boolean,
    vm: GlimpseViewModel,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit
) {
    val str = LocalAppStrings.current
    // step: 0 = verify current PIN (only when isChanging), 1 = enter new 4-digit PIN, 2 = confirm 4-digit PIN
    var step by remember { mutableIntStateOf(if (isChanging) 0 else 1) }
    var firstPin by remember { mutableStateOf("") }
    var useLegacyPassphrase by remember { mutableStateOf(false) }

    val subtitle = when (step) {
        0 -> str.enterCurrentWalletPin
        1 -> str.setWalletPin4Digit
        else -> str.confirmWalletPin4Digit
    }

    if (useLegacyPassphrase && step == 0) {
        WalletLegacyPassphraseModal(
            onDismiss = { useLegacyPassphrase = false },
            onVerify = { pass ->
                if (vm.verifyWalletPasskey(pass)) {
                    useLegacyPassphrase = false
                    step = 1
                    null
                } else {
                    str.errCurrentPasskey
                }
            }
        )
    }

    WalletPinPadDialog(
        vm = vm,
        subtitle = subtitle,
        pinLength = 4,
        stepKey = step,
        showLegacyPassphraseLink = isChanging && step == 0,
        onLegacyPassphraseClick = { useLegacyPassphrase = true },
        onDismiss = onDismiss,
        onPinComplete = { pin ->
            when (step) {
                0 -> {
                    if (vm.verifyWalletPasskey(pin)) {
                        step = 1
                        null
                    } else {
                        str.errCurrentPasskey
                    }
                }
                1 -> {
                    firstPin = pin
                    step = 2
                    null
                }
                else -> {
                    if (pin == firstPin) {
                        vm.saveWalletPasskey(pin)
                        onSuccess()
                        null
                    } else {
                        str.errWalletPinMismatch
                    }
                }
            }
        }
    )
}

@Composable
fun WalletPasskeyVerifyDialog(
    vm: GlimpseViewModel,
    onDismiss: () -> Unit,
    onVerified: () -> Unit
) {
    val str = LocalAppStrings.current
    var useLegacyPassphrase by remember { mutableStateOf(false) }

    if (useLegacyPassphrase) {
        WalletLegacyPassphraseModal(
            onDismiss = { useLegacyPassphrase = false },
            onVerify = { pass ->
                if (vm.verifyWalletPasskey(pass)) {
                    useLegacyPassphrase = false
                    onVerified()
                    null
                } else {
                    str.errIncorrectPasskey
                }
            }
        )
    }

    WalletPinPadDialog(
        vm = vm,
        subtitle = str.enterWalletPin4Digit,
        pinLength = 4,
        stepKey = 0,
        showLegacyPassphraseLink = true,
        onLegacyPassphraseClick = { useLegacyPassphrase = true },
        onDismiss = onDismiss,
        onPinComplete = { pin ->
            if (vm.verifyWalletPasskey(pin)) {
                onVerified()
                null
            } else {
                str.errIncorrectPin
            }
        }
    )
}

@Composable
private fun WalletLegacyPassphraseModal(
    onDismiss: () -> Unit,
    onVerify: (String) -> String?
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    var input by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showText by remember { mutableStateOf(false) }
    val focusReq = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(80L)
        try { focusReq.requestFocus() } catch (_: Exception) {}
    }

    fun submit() {
        errorMsg = onVerify(input)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.overlayBg,
        modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
        titleContentColor = p.ink,
        textContentColor = p.ink,
        title = { Text(str.unlockPrivateWallet, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; errorMsg = null },
                    label = { Text(str.enterPasskey) },
                    singleLine = true,
                    isError = errorMsg != null,
                    visualTransformation = if (showText) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusReq)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMsg.orEmpty(),
                        fontSize = 12.sp,
                        color = Color(0xFFE5484D),
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = if (showText) str.hide else str.show,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showText = !showText }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }) {
                Text(str.unlock, fontWeight = FontWeight.Bold, color = p.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(str.cancel, color = p.muted)
            }
        }
    )
}

@Composable
private fun WalletPinPadDialog(
    vm: GlimpseViewModel,
    subtitle: String,
    pinLength: Int,
    stepKey: Int,
    showLegacyPassphraseLink: Boolean,
    onLegacyPassphraseClick: () -> Unit,
    onDismiss: () -> Unit,
    onPinComplete: (String) -> String?
) {
    val str = LocalAppStrings.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    var pin by remember(stepKey) { mutableStateOf("") }
    var errorMsg by remember(stepKey) { mutableStateOf<String?>(null) }
    var isProcessing by remember(stepKey) { mutableStateOf(false) }
    val shakeOffset = remember { Animatable(0f) }

    fun triggerErrorShake(msg: String) {
        errorMsg = msg
        if (vm.settings.hapticsEnabled) {
            try { haptic.performHapticFeedback(HapticFeedbackType.LongPress) } catch (_: Exception) {}
        }
        scope.launch {
            for (dx in listOf(-14f, 14f, -10f, 10f, -5f, 5f, 0f)) {
                shakeOffset.animateTo(dx, animationSpec = tween(durationMillis = 36))
            }
            pin = ""
            isProcessing = false
        }
    }

    fun appendDigit(digit: String) {
        if (isProcessing || pin.length >= pinLength) return
        if (vm.settings.hapticsEnabled) {
            try { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } catch (_: Exception) {}
        }
        errorMsg = null
        val updated = pin + digit
        pin = updated
        if (updated.length == pinLength) {
            isProcessing = true
            scope.launch {
                delay(120L)
                val err = onPinComplete(updated)
                if (err != null) {
                    triggerErrorShake(err)
                } else {
                    pin = ""
                    isProcessing = false
                }
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF0D1424),
                            Color(0xFF151E32),
                            Color(0xFF0B111E)
                        )
                    )
                )
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp)
            ) {
                // Top-left circular outlined back button matching reference
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val backInteraction = remember { MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .springPress(backInteraction, 0.85f)
                            .clip(CircleShape)
                            .border(1.5.dp, Color.White.copy(alpha = 0.72f), CircleShape)
                            .clickable(interactionSource = backInteraction, indication = null) { onDismiss() }
                    ) {
                        Icon(
                            imageVector = BrokenIcons.ArrowBack,
                            contentDescription = str.back,
                            tint = Color.White.copy(alpha = 0.90f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(Modifier.weight(0.55f))

                // Top Circular Badge with rounded padlock & 3 dots inside
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(86.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.08f))
                ) {
                    WalletPinPadLockIcon(
                        color = Color.White.copy(alpha = 0.90f),
                        modifier = Modifier.size(40.dp)
                    )
                }

                Spacer(Modifier.height(22.dp))

                Text(
                    text = str.privateWallet,
                    fontSize = 25.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    textAlign = TextAlign.Center
                )

                Spacer(Modifier.height(8.dp))

                AnimatedContent(
                    targetState = subtitle,
                    transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                    label = "pinSubtitle"
                ) { text ->
                    Text(
                        text = text,
                        fontSize = 13.5.sp,
                        color = Color(0xFF98A3B8),
                        textAlign = TextAlign.Center
                    )
                }

                Spacer(Modifier.height(24.dp))

                // 4 Circular PIN Dots
                Row(
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.offset { IntOffset(shakeOffset.value.roundToInt(), 0) }
                ) {
                    for (idx in 0 until pinLength) {
                        val filled = idx < pin.length
                        val hasErr = errorMsg != null
                        Box(
                            modifier = Modifier
                                .size(14.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        hasErr -> Color(0xFFFF5C6C).copy(alpha = 0.35f)
                                        filled -> Color.White
                                        else -> Color.Transparent
                                    }
                                )
                                .border(
                                    width = 1.5.dp,
                                    color = when {
                                        hasErr -> Color(0xFFFF5C6C)
                                        filled -> Color.White
                                        else -> Color.White.copy(alpha = 0.36f)
                                    },
                                    shape = CircleShape
                                )
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = errorMsg != null,
                        enter = fadeIn(tween(150)),
                        exit = fadeOut(tween(150))
                    ) {
                        Text(
                            text = errorMsg.orEmpty(),
                            fontSize = 12.sp,
                            color = Color(0xFFFF6B7A),
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                Spacer(Modifier.weight(0.45f))

                // 3x4 Circular PIN Keypad
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    val rows = listOf(
                        listOf("1", "2", "3"),
                        listOf("4", "5", "6"),
                        listOf("7", "8", "9")
                    )
                    rows.forEach { rowDigits ->
                        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                            rowDigits.forEach { d ->
                                PinDigitCircleButton(digit = d, onClick = { appendDigit(d) })
                            }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(28.dp)
                    ) {
                        val clearInteraction = remember { MutableInteractionSource() }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(70.dp)
                                .springPress(clearInteraction, 0.86f)
                                .clip(CircleShape)
                                .clickable(interactionSource = clearInteraction, indication = null) {
                                    errorMsg = null
                                    if (pin.isNotEmpty()) {
                                        pin = ""
                                    } else {
                                        onDismiss()
                                    }
                                }
                        ) {
                            Icon(
                                imageVector = BrokenIcons.Close,
                                contentDescription = str.clear,
                                tint = Color.White.copy(alpha = 0.82f),
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        PinDigitCircleButton(digit = "0", onClick = { appendDigit("0") })

                        val backspaceInteraction = remember { MutableInteractionSource() }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(70.dp)
                                .springPress(backspaceInteraction, 0.86f)
                                .clip(CircleShape)
                                .clickable(interactionSource = backspaceInteraction, indication = null) {
                                    if (!isProcessing && pin.isNotEmpty()) {
                                        errorMsg = null
                                        pin = pin.dropLast(1)
                                    }
                                }
                        ) {
                            WalletPinBackspaceIcon(
                                badgeColor = Color.White.copy(alpha = 0.78f),
                                cutColor = Color(0xFF0E1525),
                                modifier = Modifier.size(26.dp, 19.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.height(28.dp)
                ) {
                    if (showLegacyPassphraseLink) {
                        Text(
                            text = str.usePassphraseInstead,
                            fontSize = 11.5.sp,
                            color = Color(0xFF8B97AD),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onLegacyPassphraseClick() }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PinDigitCircleButton(
    digit: String,
    onClick: () -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(70.dp)
            .springPress(interaction, 0.88f)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.04f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
    ) {
        Text(
            text = digit,
            fontSize = 24.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White
        )
    }
}

@Composable
private fun WalletPinPadLockIcon(
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val strokePx = 2.4.dp.toPx()

        // Top shackle arch
        val shackleW = w * 0.42f
        val shackleH = h * 0.34f
        val shackleLeft = (w - shackleW) / 2f
        val shackleTop = h * 0.12f
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(shackleLeft, shackleTop),
            size = Size(shackleW, shackleH * 1.45f),
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        drawLine(
            color = color,
            start = Offset(shackleLeft, shackleTop + shackleH * 0.72f),
            end = Offset(shackleLeft, h * 0.43f),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(shackleLeft + shackleW, shackleTop + shackleH * 0.72f),
            end = Offset(shackleLeft + shackleW, h * 0.43f),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )

        // Rounded padlock body
        val bodyLeft = w * 0.16f
        val bodyTop = h * 0.43f
        val bodyW = w * 0.68f
        val bodyH = h * 0.45f
        val cr = 6.dp.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyW, bodyH),
            cornerRadius = CornerRadius(cr, cr),
            style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round)
        )

        // 3 horizontal PIN dots inside the padlock body
        val cy = bodyTop + bodyH * 0.52f
        val dotR = 1.6.dp.toPx()
        val spread = bodyW * 0.24f
        drawCircle(color = color, radius = dotR, center = Offset(w / 2f - spread, cy))
        drawCircle(color = color, radius = dotR, center = Offset(w / 2f, cy))
        drawCircle(color = color, radius = dotR, center = Offset(w / 2f + spread, cy))
    }
}

@Composable
private fun WalletPinBackspaceIcon(
    badgeColor: Color,
    cutColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.28f, 0f)
            lineTo(w * 0.92f, 0f)
            lineTo(w, h * 0.14f)
            lineTo(w, h * 0.86f)
            lineTo(w * 0.92f, h)
            lineTo(w * 0.28f, h)
            lineTo(0f, h * 0.50f)
            close()
        }
        drawPath(path = path, color = badgeColor)

        val cx = w * 0.60f
        val cy = h * 0.50f
        val r = h * 0.21f
        val xStroke = 1.9.dp.toPx()
        drawLine(
            color = cutColor,
            start = Offset(cx - r, cy - r),
            end = Offset(cx + r, cy + r),
            strokeWidth = xStroke,
            cap = StrokeCap.Round
        )
        drawLine(
            color = cutColor,
            start = Offset(cx + r, cy - r),
            end = Offset(cx - r, cy + r),
            strokeWidth = xStroke,
            cap = StrokeCap.Round
        )
    }
}
