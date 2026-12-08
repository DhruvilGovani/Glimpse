package com.glimpse.files.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glimpse.files.data.FileItem
import com.glimpse.files.data.WalletItem
import kotlinx.coroutines.delay

@Composable
fun PrivateWalletOverlayScreen(vm: GlimpseViewModel) {
    val p = LocalGlimpsePalette.current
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
                    contentDescription = "Back",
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
                                        text = "Search in Private Wallet...",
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
                                contentDescription = "Close search",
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
                            text = "Private Wallet",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = p.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val count = vm.walletItems.size
                        Text(
                            text = if (count == 0) "Empty · Hidden from Glimpse" else "$count hidden file${if (count == 1) "" else "s"}",
                            fontSize = 12.sp,
                            color = p.muted,
                            maxLines = 1
                        )
                    }

                    GlassCircleButton(
                        icon = BrokenIcons.Search,
                        contentDescription = "Search wallet",
                        onClick = { isSearchOpen = true }
                    )
                    GlassCircleButton(
                        icon = BrokenIcons.Add,
                        contentDescription = "Add files to wallet",
                        tint = p.accent,
                        onClick = { showAddPicker = true }
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            when {
                vm.isWalletLoading -> {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Text("Unlocking vault...", color = p.muted, fontSize = 14.sp)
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
                                    text = "Your Private Wallet is empty",
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.ink,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "Files added here are moved into isolated storage and will never appear in Browse, Categories, Recent, or Search.",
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
                                        text = "Add files",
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
                            text = "No matching files in Private Wallet",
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
                                            text = "${formatBytes(wItem.size)}, ${formatRelativeTime(wItem.addedAtMs)}",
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
                                            contentDescription = "Wallet item options",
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
                    text = "${formatBytes(item.size)} · From $origFolder",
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
                    label = "Move out",
                    tint = p.accent,
                    modifier = Modifier.weight(1f)
                ) {
                    onDismiss()
                    vm.restoreWalletItem(item)
                }
                WalletActionTile(
                    icon = BrokenIcons.OpenInNew,
                    label = "Open with",
                    tint = p.ink,
                    modifier = Modifier.weight(1f)
                ) {
                    onDismiss()
                    vm.openFileWith(fileItem)
                }
                WalletActionTile(
                    icon = BrokenIcons.Share,
                    label = "Share",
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
                    text = "Delete permanently",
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
                        text = "Add files to Wallet",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink
                    )
                    Text(
                        text = pickerPath.joinToString("/").ifEmpty { "Internal storage" },
                        fontSize = 12.sp,
                        color = p.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (picked.isNotEmpty()) {
                    Text(
                        text = "${picked.size} selected",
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
                        text = "← Back to ${pickerPath.dropLast(1).lastOrNull() ?: "Internal storage"}",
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
                            Text("Loading...", color = p.muted, fontSize = 13.sp)
                        }
                    }
                    entries.isEmpty() -> {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            Text("Empty folder", color = p.muted, fontSize = 13.sp)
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
                                            text = if (item.isDir) "${item.itemCount} items" else formatBytes(item.size),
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
                        text = "Move out of public storage",
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.ink
                    )
                    Text(
                        text = if (removeOriginals) "Removes original so it won't show anywhere outside" else "Keeps a copy in original folder",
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
                    text = if (picked.isEmpty()) "Select files to add"
                    else "${if (removeOriginals) "Move" else "Copy"} ${picked.size} file${if (picked.size == 1) "" else "s"} to Wallet",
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
    val p = LocalGlimpsePalette.current
    var currentInput by remember { mutableStateOf("") }
    var newInput by remember { mutableStateOf("") }
    var confirmInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showText by remember { mutableStateOf(false) }

    val visual = if (showText) VisualTransformation.None else PasswordVisualTransformation()

    fun submit() {
        if (isChanging && !vm.verifyWalletPasskey(currentInput)) {
            errorMsg = "Current passkey is incorrect"
            return
        }
        if (newInput.length < 4) {
            errorMsg = "Passkey must be at least 4 characters"
            return
        }
        if (newInput != confirmInput) {
            errorMsg = "Passkeys do not match"
            return
        }
        vm.saveWalletPasskey(newInput)
        onSuccess()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.overlayBg,
        modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
        titleContentColor = p.ink,
        textContentColor = p.ink,
        title = {
            Text(
                text = if (isChanging) "Change wallet passkey" else "Set wallet passkey",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Used to unlock your Private Wallet.",
                    fontSize = 12.5.sp,
                    color = p.muted
                )
                if (isChanging) {
                    OutlinedTextField(
                        value = currentInput,
                        onValueChange = { currentInput = it; errorMsg = null },
                        label = { Text("Current passkey") },
                        singleLine = true,
                        visualTransformation = visual,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = newInput,
                    onValueChange = { newInput = it; errorMsg = null },
                    label = { Text("New passkey (4+ chars)") },
                    singleLine = true,
                    visualTransformation = visual,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmInput,
                    onValueChange = { confirmInput = it; errorMsg = null },
                    label = { Text("Confirm passkey") },
                    singleLine = true,
                    visualTransformation = visual,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AnimatedVisibility(visible = errorMsg != null, enter = fadeIn(), exit = fadeOut()) {
                        Text(
                            text = errorMsg.orEmpty(),
                            fontSize = 12.sp,
                            color = Color(0xFFE5484D),
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Text(
                        text = if (showText) "Hide" else "Show",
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
                Text("Save", fontWeight = FontWeight.Bold, color = p.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = p.muted)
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
    val p = LocalGlimpsePalette.current
    var input by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showText by remember { mutableStateOf(false) }
    val focusReq = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(80L)
        try { focusReq.requestFocus() } catch (_: Exception) {}
    }

    fun tryVerify() {
        if (vm.verifyWalletPasskey(input)) {
            onVerified()
        } else {
            errorMsg = "Incorrect passkey"
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.overlayBg,
        modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
        titleContentColor = p.ink,
        textContentColor = p.ink,
        title = { Text("Unlock Private Wallet", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it; errorMsg = null },
                    label = { Text("Enter passkey") },
                    singleLine = true,
                    isError = errorMsg != null,
                    visualTransformation = if (showText) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { tryVerify() }),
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
                        text = if (showText) "Hide" else "Show",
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
            TextButton(onClick = { tryVerify() }) {
                Text("Unlock", fontWeight = FontWeight.Bold, color = p.accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = p.muted)
            }
        }
    )
}
