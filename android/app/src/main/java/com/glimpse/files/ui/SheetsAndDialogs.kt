package com.glimpse.files.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import kotlin.math.roundToInt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glimpse.files.data.ArchiveEngine
import com.glimpse.files.data.ArchiveFormat
import com.glimpse.files.data.ArchiveProgressState
import com.glimpse.files.data.ClipboardState
import com.glimpse.files.data.CompressionPreset
import com.glimpse.files.data.FileItem

private data class SheetActionSpec(
    val icon: ImageVector,
    val label: String,
    val tint: Color? = null,
    val onClick: () -> Unit
)

@Composable
fun FileActionBottomSheet(
    item: FileItem,
    vm: GlimpseViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val isArchive = item.ext in ArchiveEngine.SUPPORTED_ARCHIVE_EXTS

    val actions = buildList {
        add(SheetActionSpec(BrokenIcons.ContentCopy, str.copy) {
            onDismiss()
            vm.clipboard = ClipboardState(listOf(item), item.pathSegments, isMove = false)
            if (vm.overlays.isNotEmpty()) {
                vm.overlays.clear()
                vm.activeTab = 1
            }
            vm.showToast(str.toastCopied(isMove = false, count = 1))
        })
        add(SheetActionSpec(BrokenIcons.DriveFileMove, str.move) {
            onDismiss()
            vm.clipboard = ClipboardState(listOf(item), item.pathSegments, isMove = true)
            if (vm.overlays.isNotEmpty()) {
                vm.overlays.clear()
                vm.activeTab = 1
            }
            vm.showToast(str.toastCopied(isMove = true, count = 1))
        })
        add(SheetActionSpec(BrokenIcons.Edit, str.rename) {
            onDismiss()
            vm.renameTarget = item
        })
        if (!item.isDir && item.ext in EDITABLE_IMAGE_EXTS) {
            add(SheetActionSpec(BrokenIcons.Palette, str.editImage) {
                onDismiss()
                vm.openOverlay(OverlayScreen.PhotoEditor(item))
            })
        }
        if (item.isDir) {
            val targetSegs = item.pathSegments + item.name
            val isPinned = vm.settings.pinnedFolders.any { it == targetSegs }
            add(SheetActionSpec(BrokenIcons.PushPin, if (isPinned) str.unpinBtn else str.pinToHome) {
                onDismiss()
                vm.togglePinFolder(targetSegs)
            })
            add(SheetActionSpec(BrokenIcons.Archive, str.compressBtn) {
                onDismiss()
                vm.zipDialogTarget = item.pathSegments to listOf(item.name)
            })
        } else {
            add(SheetActionSpec(BrokenIcons.OpenInNew, str.openWith) {
                onDismiss()
                vm.openFileWith(item)
            })
            add(SheetActionSpec(BrokenIcons.Share, str.share) {
                onDismiss()
                vm.shareItems(listOf(item))
            })
        }
        add(SheetActionSpec(BrokenIcons.Delete, str.delete, Color(0xFFE5484D)) {
            onDismiss()
            vm.requestDeleteItems(listOf(item))
        })
        if (isArchive) {
            add(SheetActionSpec(BrokenIcons.Archive, str.inspectAction) {
                onDismiss()
                vm.openOverlay(OverlayScreen.ZipInspector(item))
            })
            add(SheetActionSpec(BrokenIcons.Download, str.extractAction) {
                onDismiss()
                vm.extractArchive(item, extractHere = false)
            })
        }
    }

    FrostedGlassBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp)
        ) {
            Text(
                text = item.name,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = p.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            val loc = item.pathSegments.joinToString("/").ifEmpty { str.internalStorage }
            val sizeStr = if (item.isDir) {
                if (p.showFolderItemCount) str.itemsCount(item.itemCount) else str.folderLabel
            } else {
                formatBytes(item.size)
            }
            Text(
                text = "$sizeStr, $loc",
                fontSize = 13.sp,
                color = p.muted
            )
            Spacer(Modifier.height(14.dp))

            actions.chunked(3).forEach { rowActions ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    rowActions.forEach { act ->
                        GlassCard(
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { act.onClick() }
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 14.dp, horizontal = 4.dp)
                            ) {
                                Icon(
                                    imageVector = act.icon,
                                    contentDescription = act.label,
                                    tint = act.tint ?: p.ink,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(
                                    text = act.label,
                                    fontSize = 12.sp,
                                    color = act.tint ?: p.ink,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                    repeat(3 - rowActions.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
fun CreateNewItemDialog(
    folderLabel: String,
    onDismiss: () -> Unit,
    onCreate: (name: String, isFolder: Boolean) -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    var isFolder by remember { mutableStateOf(true) }
    var name by remember(str) { mutableStateOf(str.newFolderDefault) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.overlayBg,
        modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
        titleContentColor = p.ink,
        textContentColor = p.ink,
        title = { Text(str.createNew, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(str.inFolder(folderLabel), fontSize = 13.sp, color = p.muted)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x28808080))
                        .padding(3.dp)
                ) {
                    listOf(true to str.folderLabel, false to str.fileLabel).forEach { (folderOpt, label) ->
                        val active = isFolder == folderOpt
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(11.dp))
                                .background(if (active) p.cardFill else Color.Transparent)
                                .clickable {
                                    isFolder = folderOpt
                                    name = if (folderOpt) str.newFolderDefault else str.newFileDefault
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            Text(
                                label,
                                fontWeight = FontWeight.SemiBold,
                                color = if (active) p.accent else p.ink
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onCreate(name, isFolder)
                onDismiss()
            }) {
                Text(str.create, fontWeight = FontWeight.Bold, color = p.accent)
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
fun RenameItemDialog(
    item: FileItem,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    var name by remember(item) { mutableStateOf(item.name) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.overlayBg,
        modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
        titleContentColor = p.ink,
        textContentColor = p.ink,
        title = { Text(str.rename, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            TextButton(onClick = {
                onRename(name)
                onDismiss()
            }) {
                Text(str.save, fontWeight = FontWeight.Bold, color = p.accent)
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
fun CompressZipDialog(
    defaultName: String,
    itemCount: Int,
    onDismiss: () -> Unit,
    onCompress: (
        outName: String,
        format: ArchiveFormat,
        preset: CompressionPreset,
        storeOnly: Boolean,
        password: String?
    ) -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    var name by remember(defaultName) { mutableStateOf(defaultName) }
    var format by remember { mutableStateOf(ArchiveFormat.Zip) }
    var preset by remember { mutableStateOf(CompressionPreset.Normal) }
    var storeOnly by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.overlayBg,
        modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
        titleContentColor = p.ink,
        textContentColor = p.ink,
        title = { Text(str.createArchiveTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (itemCount > 0) str.selectedItemsZip(itemCount) else str.compressCurrentFolder,
                    fontSize = 13.sp,
                    color = p.muted
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(str.archiveNameLabel) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(str.archiveFormatLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ArchiveFormat.entries.forEach { fmt ->
                        val active = format == fmt
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) p.accentSoft else Color(0x22808080))
                                .border(
                                    width = if (active) 1.3.dp else 1.dp,
                                    color = if (active) p.accent else Color.Transparent,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { format = fmt }
                                .padding(vertical = 9.dp)
                        ) {
                            Text(
                                text = fmt.label,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) p.accent else p.ink
                            )
                        }
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.alpha(if (storeOnly) 0.45f else 1f)
                ) {
                    Text(str.compressionLevelLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        CompressionPreset.entries.forEach { mode ->
                            val active = preset == mode && !storeOnly
                            val label = when (mode) {
                                CompressionPreset.Fast -> str.presetFast
                                CompressionPreset.Normal -> str.presetNormal
                                CompressionPreset.Maximum -> str.presetMaximum
                            }
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (active) p.accentSoft else Color(0x22808080))
                                    .border(
                                        width = if (active) 1.3.dp else 1.dp,
                                        color = if (active) p.accent else Color.Transparent,
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                    .clickable(enabled = !storeOnly) { preset = mode }
                                    .padding(vertical = 8.dp, horizontal = 4.dp)
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (active) p.accent else p.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(str.storeInsteadTitle, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                        Text(str.storeInsteadSub, fontSize = 11.5.sp, color = p.muted)
                    }
                    Switch(
                        checked = storeOnly,
                        onCheckedChange = { storeOnly = it }
                    )
                }

                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(str.archivePasswordOptional) },
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        if (password.isNotEmpty()) {
                            TextButton(onClick = { showPassword = !showPassword }) {
                                Text(if (showPassword) str.hide else str.show, fontSize = 11.5.sp, color = p.accent)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onCompress(name, format, preset, storeOnly, password.takeIf { it.isNotEmpty() })
                onDismiss()
            }) {
                Text(str.compressBtn, fontWeight = FontWeight.Bold, color = p.accent)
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
fun ArchivePasswordDialog(
    archiveName: String,
    wrongPassword: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    var password by remember(archiveName, wrongPassword) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.overlayBg,
        modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
        titleContentColor = p.ink,
        textContentColor = p.ink,
        title = { Text(str.archivePasswordTitle, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = archiveName,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (wrongPassword) {
                    Text(str.wrongArchivePassword, fontSize = 12.sp, color = Color(0xFFE5484D))
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(str.enterPasswordLabel) },
                    isError = wrongPassword,
                    singleLine = true,
                    visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        if (password.isNotEmpty()) {
                            TextButton(onClick = { showPassword = !showPassword }) {
                                Text(if (showPassword) str.hide else str.show, fontSize = 11.5.sp, color = p.accent)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = password.isNotEmpty(),
                onClick = { onSubmit(password) }
            ) {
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
fun ArchiveProgressDialog(
    state: ArchiveProgressState,
    onBackground: () -> Unit,
    onCancel: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val pct = (state.fraction * 100f).roundToInt().coerceIn(0, 100)
    val archiveAccent = Color(0xFFE8960F)

    AlertDialog(
        onDismissRequest = {},
        containerColor = p.overlayBg,
        modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
        titleContentColor = p.ink,
        textContentColor = p.ink,
        title = {
            Text(
                text = if (state.isCompress) str.compressingArchiveTitle else str.extractingArchiveTitle,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = state.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (state.currentEntry.isNotEmpty()) {
                    Text(
                        text = state.currentEntry,
                        fontSize = 12.sp,
                        color = p.muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(Color(0x30808080))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(state.fraction.coerceIn(0.03f, 1f))
                            .height(8.dp)
                            .clip(CircleShape)
                            .background(archiveAccent)
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val sizeText = if (state.totalBytes > 0L) {
                        "${formatBytes(state.completedBytes)} / ${formatBytes(state.totalBytes)}"
                    } else {
                        formatBytes(state.completedBytes)
                    }
                    Text(sizeText, fontSize = 12.sp, color = p.muted)
                    Text("$pct%", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = archiveAccent)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onBackground) {
                Text(str.backgroundBtn, fontWeight = FontWeight.SemiBold, color = p.accent)
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) {
                Text(str.cancel, fontWeight = FontWeight.Bold, color = Color(0xFFE5484D))
            }
        }
    )
}

@Composable
fun PinFolderPickerDialog(
    vm: GlimpseViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val curPath = vm.pinPickerPath
    val titleText = curPath.lastOrNull() ?: str.internalStorage

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.overlayBg,
        modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
        titleContentColor = p.ink,
        textContentColor = p.ink,
        title = {
            Text(
                text = str.pinFoldersTitle(titleText),
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (curPath.isNotEmpty()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0x22808080))
                            .clickable { vm.loadPinPickerPath(curPath.dropLast(1)) }
                            .padding(horizontal = 12.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = str.backTo(curPath.dropLast(1).lastOrNull() ?: str.internalShort),
                            fontWeight = FontWeight.SemiBold,
                            color = p.accent,
                            fontSize = 13.sp
                        )
                    }
                }

                if (vm.pinPickerFolders.isEmpty()) {
                    Text(
                        text = str.noSubfoldersHere,
                        fontSize = 13.sp,
                        color = p.muted,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    androidx.compose.foundation.lazy.LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.height((LocalGlimpseMetrics.current.screenHeightDp * 0.32f).dp)
                    ) {
                        items(vm.pinPickerFolders.size) { idx ->
                            val folder = vm.pinPickerFolders[idx]
                            val segs = folder.pathSegments + folder.name
                            val isPinned = vm.settings.pinnedFolders.any { it == segs }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isPinned) p.accentSoft else p.cardFill)
                                    .clickable { vm.loadPinPickerPath(segs) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = BrokenIcons.Folder,
                                    contentDescription = null,
                                    tint = p.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = folder.name,
                                    fontWeight = FontWeight.SemiBold,
                                    color = p.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (isPinned) p.accent else Color(0x30808080))
                                        .clickable { vm.togglePinFolder(segs) }
                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Text(
                                        text = if (isPinned) str.pinnedBtn else str.pinBtn,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isPinned) Color.White else p.ink
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(str.done, fontWeight = FontWeight.Bold, color = p.accent)
            }
        }
    )
}

@Composable
fun ConfirmDeleteDialog(
    items: List<FileItem>,
    permanent: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val label = if (items.size == 1) "\"${items.first().name}\"" else str.itemsCount(items.size)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.overlayBg,
        modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
        titleContentColor = p.ink,
        textContentColor = p.ink,
        title = {
            Text(
                text = if (permanent) str.deleteForever else str.moveToRecycleBinTitle,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Text(
                text = if (permanent) str.deletePermanentBody(label) else str.moveToRecycleBinBody(label),
                fontSize = 13.sp,
                color = p.muted
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(str.delete, fontWeight = FontWeight.Bold, color = Color(0xFFE5484D))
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
fun ExitConfirmDialog(
    onDismiss: () -> Unit,
    onConfirmExit: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.overlayBg,
        modifier = Modifier.border(1.dp, p.cardBorder, RoundedCornerShape(28.dp)),
        titleContentColor = p.ink,
        textContentColor = p.ink,
        title = { Text(str.exitAppTitle, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                text = str.exitAppBody,
                fontSize = 13.sp,
                color = p.muted
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirmExit) {
                Text(str.exitBtn, fontWeight = FontWeight.Bold, color = p.accent)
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
fun HomeUpdatePromptSheet(
    vm: GlimpseViewModel,
    onDismiss: () -> Unit
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val rel = vm.latestRelease ?: return
    val isDownloaded = vm.downloadedApkFile?.isFile == true &&
        vm.downloadedApkVersion == rel.versionName

    FrostedGlassBottomSheet(onDismissRequest = onDismiss) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(p.accentSoft)
                        .border(1.dp, p.accent, RoundedCornerShape(14.dp))
                ) {
                    Icon(
                        imageVector = BrokenIcons.Download,
                        contentDescription = null,
                        tint = p.accent,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = str.updateAvailable,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.ink
                    )
                    val szPart = if (rel.apkSizeBytes > 0L) " · ${formatBytes(rel.apkSizeBytes)}" else ""
                    Text(
                        text = str.updateBannerSub(vm.installedVersionName, rel.tagName, szPart),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.accent
                    )
                }
            }

            val releaseNotesRaw = rel.changelog.ifEmpty { str.updateChangelogFallback }
            val releaseNotes = remember(releaseNotesRaw, p.ink, p.accent, p.isDark) {
                parseChangelogMarkdown(
                    raw = releaseNotesRaw,
                    headingColor = p.ink,
                    codeBg = if (p.isDark) Color(0x33FFFFFF) else Color(0x18000000),
                    codeColor = p.accent
                )
            }
            var notesExpanded by remember(rel.tagName) { mutableStateOf(false) }
            var notesOverflowing by remember(rel.tagName) { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = if (notesExpanded) {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState())
                    } else {
                        Modifier.fillMaxWidth()
                    }
                ) {
                    Text(
                        text = releaseNotes,
                        fontSize = 13.sp,
                        color = p.muted,
                        maxLines = if (notesExpanded) Int.MAX_VALUE else 4,
                        overflow = if (notesExpanded) TextOverflow.Clip else TextOverflow.Ellipsis,
                        onTextLayout = { layout ->
                            if (!notesExpanded && layout.hasVisualOverflow) {
                                notesOverflowing = true
                            }
                        }
                    )
                }
                if (notesOverflowing || notesExpanded) {
                    Text(
                        text = if (notesExpanded) str.showLess else str.showMore,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = p.accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { notesExpanded = !notesExpanded }
                            .padding(vertical = 2.dp, horizontal = 2.dp)
                    )
                }
            }

            if (vm.isDownloadingUpdate) {
                val pct = (vm.updateDownloadProgress * 100f).roundToInt().coerceIn(0, 100)
                val dlStr = formatBytes(vm.updateDownloadedBytes.coerceAtLeast(1024L))
                val totStr = if (vm.updateTotalBytes > 0L) " / ${formatBytes(vm.updateTotalBytes)}" else ""
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(str.downloadingApk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                        Text("$pct% · $dlStr$totStr", fontSize = 12.sp, color = p.accent)
                    }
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
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(p.accentSoft)
                    .border(1.2.dp, p.accent, RoundedCornerShape(16.dp))
                    .clickable(enabled = !vm.isDownloadingUpdate) {
                        vm.downloadAndInstallUpdate()
                    }
                    .padding(vertical = 13.dp)
            ) {
                Text(
                    text = when {
                        vm.isDownloadingUpdate -> str.downloading
                        isDownloaded -> str.installTag(rel.tagName)
                        else -> str.updateNow
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.accent
                )
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x20808080))
                        .clickable { vm.dismissHomeUpdatePrompt(neverAgain = false) }
                        .padding(vertical = 10.dp)
                ) {
                    Text(str.later, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.ink)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x20808080))
                        .clickable { vm.dismissHomeUpdatePrompt(neverAgain = true) }
                        .padding(vertical = 10.dp)
                ) {
                    Text(str.neverOnHome, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = p.muted)
                }
            }

            Spacer(Modifier.height(10.dp))
        }
    }
}

fun parseChangelogMarkdown(
    raw: String,
    headingColor: Color,
    codeBg: Color,
    codeColor: Color
): AnnotatedString = buildAnnotatedString {
    val lines = raw.replace("\r\n", "\n").replace("\r", "\n").split("\n")
    val headingRegex = Regex("^(#{1,6})\\s+(.+)$")
    val bulletRegex = Regex("^(\\s*)([*\\-])\\s+(.+)$")
    val hrRegex = Regex("^(\\*\\s*){3,}$|^(-\\s*){3,}$|^(_\\s*){3,}$")

    var emittedAny = false
    for (rawLine in lines) {
        val trimmedEnd = rawLine.trimEnd()
        val trimmed = trimmedEnd.trim()
        if (hrRegex.matches(trimmed)) {
            continue
        }
        if (emittedAny) append('\n')
        emittedAny = true

        val headingMatch = headingRegex.matchEntire(trimmed)
        if (headingMatch != null) {
            val level = headingMatch.groupValues[1].length
            val body = headingMatch.groupValues[2].trim()
            val start = length
            appendInlineMarkdown(
                text = body,
                headingColor = headingColor,
                codeBg = codeBg,
                codeColor = codeColor
            )
            addStyle(
                style = SpanStyle(
                    fontWeight = FontWeight.Bold,
                    color = headingColor,
                    fontSize = if (level <= 2) 14.sp else 13.5.sp
                ),
                start = start,
                end = length
            )
            continue
        }

        val bulletMatch = bulletRegex.matchEntire(trimmedEnd)
        if (bulletMatch != null) {
            val indent = bulletMatch.groupValues[1].length
            val body = bulletMatch.groupValues[3]
            append(if (indent >= 2) "  ◦ " else "• ")
            appendInlineMarkdown(
                text = body,
                headingColor = headingColor,
                codeBg = codeBg,
                codeColor = codeColor
            )
            continue
        }

        appendInlineMarkdown(
            text = trimmedEnd,
            headingColor = headingColor,
            codeBg = codeBg,
            codeColor = codeColor
        )
    }
}

private fun AnnotatedString.Builder.appendInlineMarkdown(
    text: String,
    headingColor: Color,
    codeBg: Color,
    codeColor: Color
) {
    val n = text.length
    var i = 0
    while (i < n) {
        val ch = text[i]

        // Inline code: `code`
        if (ch == '`') {
            val end = text.indexOf('`', i + 1)
            if (end > i + 1) {
                val start = length
                append(text.substring(i + 1, end))
                addStyle(
                    style = SpanStyle(
                        fontFamily = FontFamily.Monospace,
                        background = codeBg,
                        color = codeColor
                    ),
                    start = start,
                    end = length
                )
                i = end + 1
                continue
            }
        }

        // Bold + Italic: ***text***
        if (i + 2 < n && text[i] == '*' && text[i + 1] == '*' && text[i + 2] == '*') {
            val end = text.indexOf("***", i + 3)
            if (end > i + 3) {
                val start = length
                append(text.substring(i + 3, end))
                addStyle(
                    style = SpanStyle(
                        fontWeight = FontWeight.Bold,
                        fontStyle = FontStyle.Italic,
                        color = headingColor
                    ),
                    start = start,
                    end = length
                )
                i = end + 3
                continue
            }
        }

        // Bold: **text** or __text__
        if (i + 1 < n && ((ch == '*' && text[i + 1] == '*') || (ch == '_' && text[i + 1] == '_'))) {
            val marker = text.substring(i, i + 2)
            val end = text.indexOf(marker, i + 2)
            if (end > i + 2 && !text[i + 2].isWhitespace() && !text[end - 1].isWhitespace()) {
                val start = length
                append(text.substring(i + 2, end))
                addStyle(
                    style = SpanStyle(
                        fontWeight = FontWeight.Bold,
                        color = headingColor
                    ),
                    start = start,
                    end = length
                )
                i = end + 2
                continue
            }
        }

        // Italic: *text* or _text_ (word-bounded for underscore so snake_case stays intact)
        if (ch == '*' || (ch == '_' && (i == 0 || !text[i - 1].isLetterOrDigit()))) {
            val end = text.indexOf(ch, i + 1)
            val nextOk = i + 1 < n && !text[i + 1].isWhitespace()
            val prevOk = end > i + 1 && !text[end - 1].isWhitespace()
            val trailOk = ch == '*' || end + 1 >= n || !text[end + 1].isLetterOrDigit()
            if (end > i + 1 && nextOk && prevOk && trailOk) {
                val start = length
                append(text.substring(i + 1, end))
                addStyle(
                    style = SpanStyle(fontStyle = FontStyle.Italic),
                    start = start,
                    end = length
                )
                i = end + 1
                continue
            }
        }

        append(ch)
        i++
    }
}
