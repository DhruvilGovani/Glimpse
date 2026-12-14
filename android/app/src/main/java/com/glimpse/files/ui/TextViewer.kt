package com.glimpse.files.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glimpse.files.data.FileItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class TextSearchHit(
    val lineIndex: Int,
    val lineStartCol: Int,
    val lineEndCol: Int,
    val absStart: Int,
    val absEnd: Int
)

private fun findTextSearchHits(lines: List<String>, rawQuery: String): List<TextSearchHit> {
    val q = rawQuery.trim()
    if (q.isEmpty() || lines.isEmpty()) return emptyList()
    val out = ArrayList<TextSearchHit>()
    var absOffset = 0
    for (lineIdx in lines.indices) {
        val line = lines[lineIdx]
        var searchFrom = 0
        while (searchFrom <= line.length - q.length) {
            val found = line.indexOf(q, startIndex = searchFrom, ignoreCase = true)
            if (found < 0) break
            out.add(
                TextSearchHit(
                    lineIndex = lineIdx,
                    lineStartCol = found,
                    lineEndCol = found + q.length,
                    absStart = absOffset + found,
                    absEnd = absOffset + found + q.length
                )
            )
            searchFrom = found + q.length.coerceAtLeast(1)
            if (out.size >= 5000) return out
        }
        absOffset += line.length + 1
    }
    return out
}

@Composable
fun TextViewerOverlayScreen(
    item: FileItem,
    vm: GlimpseViewModel
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    var isLoading by remember(item.fullRelativePath) { mutableStateOf(true) }
    var loadError by remember(item.fullRelativePath) { mutableStateOf<String?>(null) }
    var savedText by remember(item.fullRelativePath) { mutableStateOf("") }
    var currentText by remember(item.fullRelativePath) { mutableStateOf("") }
    var lineEnding by remember(item.fullRelativePath) { mutableStateOf("\n") }
    var isTruncated by remember(item.fullRelativePath) { mutableStateOf(false) }

    // Viewer toggles
    var showLineNumbers by remember { mutableStateOf(true) }
    var editLocked by remember(item.fullRelativePath) { mutableStateOf(true) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var showUnsavedDialog by remember { mutableStateOf(false) }

    // Search state
    var isSearchOpen by remember(item.fullRelativePath) { mutableStateOf(false) }
    var searchQuery by remember(item.fullRelativePath) { mutableStateOf("") }
    var activeHitIndex by remember(item.fullRelativePath) { mutableIntStateOf(-1) }
    val searchFocusRequester = remember { FocusRequester() }

    val savedResume = remember(item.fullRelativePath) { vm.getDocResumePosition(item) }
    val readListState = rememberLazyListState(
        initialFirstVisibleItemIndex = savedResume.first,
        initialFirstVisibleItemScrollOffset = savedResume.second
    )
    val readHorizScroll = rememberScrollState()
    val editVertScroll = rememberScrollState()
    val editHorizScroll = rememberScrollState()

    // Load file asynchronously
    LaunchedEffect(item.fullRelativePath, item.modifiedMs) {
        isLoading = true
        loadError = null
        val res = vm.repo.readTextFile(item, vm.isShizukuActive)
        res.onSuccess { payload ->
            savedText = payload.text
            currentText = payload.text
            lineEnding = payload.lineEnding
            isTruncated = payload.isTruncated
            isLoading = false
        }.onFailure { err ->
            loadError = err.message ?: str.unableToReadFile
            isLoading = false
        }
    }

    val lines by remember(currentText) {
        derivedStateOf {
            if (currentText.isEmpty()) listOf("") else currentText.split("\n")
        }
    }
    val totalLines = lines.size
    val hasUnsavedChanges = currentText != savedText

    fun persistTextPosition() {
        if (isLoading || loadError != null || totalLines <= 0) return
        val maxLine = (totalLines - 1).coerceAtLeast(0)
        if (editLocked) {
            vm.saveDocResumePosition(
                item,
                readListState.firstVisibleItemIndex.coerceIn(0, maxLine),
                readListState.firstVisibleItemScrollOffset
            )
        } else {
            val lineHeightPx = with(density) { 21.dp.toPx() }.coerceAtLeast(1f)
            val estLine = (editVertScroll.value / lineHeightPx).toInt().coerceIn(0, maxLine)
            vm.saveDocResumePosition(item, estLine, 0)
        }
    }

    val visibleReadLine by remember { derivedStateOf { readListState.firstVisibleItemIndex } }
    val visibleReadOffset by remember { derivedStateOf { readListState.firstVisibleItemScrollOffset } }
    LaunchedEffect(isLoading, item.fullRelativePath) {
        if (!isLoading && loadError == null && totalLines > 0 && savedResume.first >= totalLines) {
            try { readListState.scrollToItem((totalLines - 1).coerceAtLeast(0)) } catch (_: Exception) {}
        }
    }
    LaunchedEffect(item.fullRelativePath, visibleReadLine, visibleReadOffset, editVertScroll.value, editLocked, isLoading) {
        if (isLoading || loadError != null || totalLines <= 0) return@LaunchedEffect
        delay(350L)
        persistTextPosition()
    }
    DisposableEffect(item.fullRelativePath) {
        onDispose { persistTextPosition() }
    }

    val maxLineChars by remember(lines) {
        derivedStateOf {
            var m = 0
            for (l in lines) {
                if (l.length > m) m = l.length
            }
            m
        }
    }

    val searchHits by remember(lines, searchQuery, isSearchOpen) {
        derivedStateOf {
            if (!isSearchOpen || searchQuery.isBlank()) emptyList()
            else findTextSearchHits(lines, searchQuery)
        }
    }

    val hitsByLine by remember(searchHits) {
        derivedStateOf { searchHits.groupBy { it.lineIndex } }
    }

    fun jumpToHit(index: Int, hits: List<TextSearchHit> = searchHits) {
        if (index !in hits.indices) return
        activeHitIndex = index
        val targetLine = hits[index].lineIndex
        scope.launch {
            if (editLocked) {
                try {
                    readListState.animateScrollToItem((targetLine - 3).coerceAtLeast(0))
                } catch (_: Exception) {}
            } else {
                val lineHeightPx = with(density) { 21.dp.toPx() }
                val targetY = ((targetLine - 3).coerceAtLeast(0) * lineHeightPx).toInt()
                try {
                    editVertScroll.animateScrollTo(targetY.coerceIn(0, editVertScroll.maxValue))
                } catch (_: Exception) {}
            }
        }
    }

    LaunchedEffect(searchHits) {
        if (searchHits.isNotEmpty()) {
            val firstVisible = if (editLocked) readListState.firstVisibleItemIndex else 0
            val nextIdx = searchHits.indexOfFirst { it.lineIndex >= firstVisible }.let { if (it >= 0) it else 0 }
            jumpToHit(nextIdx, searchHits)
        } else {
            activeHitIndex = -1
        }
    }

    LaunchedEffect(isSearchOpen) {
        if (isSearchOpen) {
            delay(80L)
            try { searchFocusRequester.requestFocus() } catch (_: Exception) {}
        }
    }

    fun saveFile(onSaved: (() -> Unit)? = null) {
        if (isSaving) return
        if (isTruncated) {
            vm.showToast(str.toastLargeFileReadOnly)
            return
        }
        scope.launch {
            isSaving = true
            val res = vm.repo.writeTextFile(item, currentText, lineEnding, vm.isShizukuActive)
            isSaving = false
            res.onSuccess {
                savedText = currentText
                vm.onTextFileSaved(item)
                vm.showToast(str.toastSavedName(item.name))
                onSaved?.invoke()
            }.onFailure { err ->
                vm.showToast(str.toastSaveFailed(err.message ?: ""))
            }
        }
    }

    fun handleBackAction() {
        when {
            showMoreMenu -> showMoreMenu = false
            isSearchOpen -> {
                isSearchOpen = false
                searchQuery = ""
                activeHitIndex = -1
            }
            hasUnsavedChanges -> showUnsavedDialog = true
            else -> vm.popOverlay()
        }
    }

    BackHandler { handleBackAction() }

    fun copyAllText() {
        showMoreMenu = false
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(item.name, currentText))
            vm.showToast(str.toastCopiedAllLines(totalLines))
        } catch (_: Exception) {
            vm.showToast(str.toastCouldNotCopyText)
        }
    }

    fun toggleEditLock() {
        showMoreMenu = false
        if (editLocked) {
            if (isTruncated) {
                vm.showToast(str.toastFilesOver4MbLocked)
                return
            }
            editLocked = false
            vm.showToast(str.toastEditUnlocked)
        } else {
            if (hasUnsavedChanges) {
                saveFile { editLocked = true }
            } else {
                editLocked = true
                vm.showToast(str.toastEditLocked)
            }
        }
    }

    val fileKindTag = remember(item.name, item.ext) {
        item.ext.ifBlank { "plain" }
    }

    val glassBrush = remember {
        Brush.linearGradient(listOf(Color(0x3DFFFFFF), Color(0x18FFFFFF)))
    }
    val glassBorder = Color(0x66FFFFFF)
    val textBackdrop = rememberLiquidBackdropState()
    BindLiquidBackdropScroll(readListState, textBackdrop)
    BindLiquidBackdropScroll(readHorizScroll, textBackdrop)
    BindLiquidBackdropScroll(editVertScroll, textBackdrop)
    BindLiquidBackdropScroll(editHorizScroll, textBackdrop)
    val gutterDigits = totalLines.toString().length.coerceAtLeast(2)
    val gutterWidthDp = (gutterDigits * 9 + 18).dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .imePadding()
    ) {
        val viewportWidthDp = maxWidth
        val charWidthDp = 8.4.dp
        val computedContentWidthDp = remember(maxLineChars, viewportWidthDp, showLineNumbers, gutterWidthDp) {
            val gutter = if (showLineNumbers) gutterWidthDp + 1.dp else 0.dp
            val textW = charWidthDp * (maxLineChars + 4) + 32.dp
            maxOf(viewportWidthDp, gutter + textW)
        }

        // 1. Main Pitch-Black Code / Text Surface (captured into textBackdrop)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .captureLiquidBackdrop(textBackdrop)
        ) {
        if (isLoading) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                Text(str.openingFile, color = Color(0x99FFFFFF), fontSize = 14.sp)
            }
        } else if (loadError != null) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(32.dp)) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = loadError ?: str.unableToReadFile,
                        color = Color(0xCCFFFFFF),
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(glassBrush)
                            .border(1.dp, glassBorder, CircleShape)
                            .clickable { vm.openFileWith(item) }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text(str.openWith, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        } else if (editLocked) {
            // READ-ONLY MODE: High-performance virtualized LazyColumn + jitter-free horizontal scroll
            val activeHit = searchHits.getOrNull(activeHitIndex)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .horizontalScroll(readHorizScroll)
            ) {
                SelectionContainer {
                    LazyColumn(
                        state = readListState,
                        contentPadding = PaddingValues(
                            top = if (isSearchOpen && searchQuery.isNotBlank()) 122.dp else 86.dp,
                            bottom = 72.dp
                        ),
                        modifier = Modifier
                            .width(computedContentWidthDp)
                            .fillMaxHeight()
                    ) {
                        itemsIndexed(lines) { idx, lineText ->
                            val lineHits = hitsByLine[idx]
                            val isActiveLine = activeHit?.lineIndex == idx
                            Row(
                                verticalAlignment = Alignment.Top,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isActiveLine) Color(0x18FFFFFF) else Color.Transparent)
                            ) {
                                if (showLineNumbers) {
                                    Text(
                                        text = "${idx + 1}",
                                        color = if (isActiveLine) Color(0xCCFFFFFF) else Color(0x66FFFFFF),
                                        fontSize = 12.5.sp,
                                        lineHeight = 21.sp,
                                        fontFamily = FontFamily.Monospace,
                                        textAlign = TextAlign.End,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier
                                            .width(gutterWidthDp)
                                            .padding(end = 10.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .width(1.dp)
                                            .height(21.dp)
                                            .background(Color(0x26FFFFFF))
                                    )
                                }

                                val annotated = remember(lineText, lineHits, activeHit) {
                                    if (lineHits.isNullOrEmpty()) {
                                        AnnotatedString(lineText)
                                    } else {
                                        buildAnnotatedString {
                                            append(lineText)
                                            for (h in lineHits) {
                                                val s = h.lineStartCol.coerceIn(0, lineText.length)
                                                val e = h.lineEndCol.coerceIn(s, lineText.length)
                                                val isCurr = h == activeHit
                                                addStyle(
                                                    style = SpanStyle(
                                                        background = if (isCurr) Color(0xFFFF9500) else Color(0x66FFD60A),
                                                        color = if (isCurr) Color.Black else Color.White,
                                                        fontWeight = if (isCurr) FontWeight.Bold else FontWeight.Normal
                                                    ),
                                                    start = s,
                                                    end = e
                                                )
                                            }
                                        }
                                    }
                                }

                                Text(
                                    text = annotated,
                                    color = Color.White,
                                    fontSize = 13.5.sp,
                                    lineHeight = 21.sp,
                                    fontFamily = FontFamily.Monospace,
                                    softWrap = false,
                                    modifier = Modifier.padding(start = 12.dp, end = 24.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else {
            // EDITABLE MODE (Edit Lock OFF): Pitch-black BasicTextField with synced line numbers & search highlights
            val activeHit = searchHits.getOrNull(activeHitIndex)
            val searchVisualTransform = remember(searchHits, activeHit) {
                if (searchHits.isEmpty()) {
                    VisualTransformation.None
                } else {
                    VisualTransformation { text ->
                        val built = buildAnnotatedString {
                            append(text.text)
                            for (h in searchHits) {
                                val s = h.absStart.coerceIn(0, text.text.length)
                                val e = h.absEnd.coerceIn(s, text.text.length)
                                val isCurr = h == activeHit
                                addStyle(
                                    SpanStyle(
                                        background = if (isCurr) Color(0xFFFF9500) else Color(0x66FFD60A),
                                        color = if (isCurr) Color.Black else Color.White,
                                        fontWeight = if (isCurr) FontWeight.Bold else FontWeight.Normal
                                    ),
                                    s,
                                    e
                                )
                            }
                        }
                        TransformedText(built, OffsetMapping.Identity)
                    }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .verticalScroll(editVertScroll)
                    .padding(
                        top = if (isSearchOpen && searchQuery.isNotBlank()) 122.dp else 86.dp,
                        bottom = 96.dp
                    )
            ) {
                Row(modifier = Modifier.fillMaxWidth()) {
                    if (showLineNumbers) {
                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = Modifier
                                .width(gutterWidthDp)
                                .padding(end = 10.dp)
                        ) {
                            for (lineNum in 1..totalLines) {
                                Text(
                                    text = "$lineNum",
                                    color = Color(0x66FFFFFF),
                                    fontSize = 12.5.sp,
                                    lineHeight = 21.sp,
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.End,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height((totalLines * 21).dp.coerceAtLeast(320.dp))
                                .background(Color(0x26FFFFFF))
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(editHorizScroll)
                    ) {
                        BasicTextField(
                            value = currentText,
                            onValueChange = { currentText = it },
                            textStyle = TextStyle(
                                color = Color.White,
                                fontSize = 13.5.sp,
                                lineHeight = 21.sp,
                                fontFamily = FontFamily.Monospace
                            ),
                            cursorBrush = SolidColor(p.accent),
                            visualTransformation = searchVisualTransform,
                            modifier = Modifier
                                .widthIn(min = maxOf(viewportWidthDp - if (showLineNumbers) gutterWidthDp else 0.dp, computedContentWidthDp))
                                .padding(start = 12.dp, end = 24.dp)
                        )
                    }
                }
            }
        }
        }

        // 2. Top Floating Glass Overlays: Back + Title Pill (with line count & inline Search) + More (•••)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                DarkViewerLiquidGlassSurface(
                    shape = CircleShape,
                    backdrop = textBackdrop,
                    blurDp = 6f,
                    tintTop = Color(0x56101522),
                    tintBottom = Color(0x740A0E16),
                    modifier = Modifier
                        .size(46.dp)
                        .clickable { handleBackAction() }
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
                    shape = RoundedCornerShape(24.dp),
                    backdrop = textBackdrop,
                    blurDp = 6f,
                    isActive = isSearchOpen,
                    accentColor = p.accent,
                    tintTop = if (isSearchOpen) Color(0xCE141822) else Color(0x56101522),
                    tintBottom = if (isSearchOpen) Color(0xDC0C0F16) else Color(0x740A0E16),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 16.dp, end = 6.dp)
                    ) {
                    if (isSearchOpen) {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier.weight(1f)
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = str.findInFilePlaceholder,
                                    color = Color(0x88FFFFFF),
                                    fontSize = 14.sp,
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = Color.White,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                cursorBrush = SolidColor(p.accent),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(
                                    onSearch = {
                                        if (searchHits.isNotEmpty()) {
                                            jumpToHit((activeHitIndex + 1) % searchHits.size)
                                        }
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(searchFocusRequester)
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable {
                                    if (searchQuery.isNotEmpty()) {
                                        searchQuery = ""
                                        activeHitIndex = -1
                                    } else {
                                        isSearchOpen = false
                                    }
                                }
                        ) {
                            Icon(
                                imageVector = BrokenIcons.Close,
                                contentDescription = str.clearSearchDesc,
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    } else {
                        Column(
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = item.name,
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val lineWord = if (totalLines == 1) str.lineSingular else str.linePlural
                            val editedSuffix = if (hasUnsavedChanges) str.editedSuffix else if (!editLocked) str.editingSuffix else ""
                            Text(
                                text = "$fileKindTag · $totalLines $lineWord$editedSuffix",
                                color = if (hasUnsavedChanges) p.accent else Color(0x99FFFFFF),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .clickable {
                                    showMoreMenu = false
                                    isSearchOpen = true
                                }
                        ) {
                            Icon(
                                imageVector = BrokenIcons.Search,
                                contentDescription = str.searchInFileDesc,
                                tint = Color.White,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    }
                }

                DarkViewerLiquidGlassSurface(
                    shape = CircleShape,
                    backdrop = textBackdrop,
                    blurDp = 6f,
                    isActive = showMoreMenu,
                    accentColor = Color.White,
                    tintTop = Color(0x56101522),
                    tintBottom = Color(0x740A0E16),
                    modifier = Modifier
                        .size(46.dp)
                        .clickable { showMoreMenu = !showMoreMenu }
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = BrokenIcons.MoreHoriz,
                            contentDescription = str.moreOptionsDesc,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            // Search Match Navigation Pill directly under title bar
            AnimatedVisibility(
                visible = isSearchOpen && searchQuery.trim().isNotEmpty(),
                enter = fadeIn() + scaleIn(initialScale = 0.94f),
                exit = fadeOut() + scaleOut(targetScale = 0.94f)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clip(CircleShape)
                        .background(Color(0xE614171F))
                        .border(1.dp, Color(0x45FFFFFF), CircleShape)
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = if (searchHits.isEmpty()) str.noMatches else "${activeHitIndex + 1} / ${searchHits.size}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (searchHits.isNotEmpty()) Color.White else Color(0x99FFFFFF)
                    )
                    if (searchHits.isNotEmpty()) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(0x1EFFFFFF))
                                .clickable {
                                    val prev = if (activeHitIndex - 1 >= 0) activeHitIndex - 1 else searchHits.lastIndex
                                    jumpToHit(prev)
                                }
                        ) {
                            Icon(BrokenIcons.ChevronLeft, contentDescription = str.prevMatchDesc, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Color(0x1EFFFFFF))
                                .clickable {
                                    jumpToHit((activeHitIndex + 1) % searchHits.size)
                                }
                        ) {
                            Icon(BrokenIcons.ChevronRight, contentDescription = str.nextMatchDesc, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // 3. Compact Top-Right More Menu (Show line numbers, Edit lock, Copy all text)
        AnimatedVisibility(
            visible = showMoreMenu,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.92f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(top = 68.dp, end = 16.dp)
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .width(234.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xF2181C26), Color(0xEE0D1017))))
                    .border(1.dp, Color(0x50FFFFFF), RoundedCornerShape(18.dp))
                    .padding(12.dp)
            ) {
                TextMenuChip(
                    icon = BrokenIcons.FormatListBulleted,
                    title = str.showLineNumbers,
                    value = if (showLineNumbers) str.onLabel else str.offLabel,
                    highlighted = showLineNumbers,
                    accentColor = p.accent,
                    onClick = { showLineNumbers = !showLineNumbers }
                )
                TextMenuChip(
                    icon = if (editLocked) BrokenIcons.Lock else BrokenIcons.LockOpen,
                    title = str.editLock,
                    value = if (editLocked) str.lockedLabel else str.unlockedLabel,
                    highlighted = !editLocked,
                    accentColor = p.accent,
                    onClick = { toggleEditLock() }
                )
                TextMenuChip(
                    icon = BrokenIcons.ContentCopy,
                    title = str.copyAllText,
                    value = "",
                    highlighted = false,
                    accentColor = p.accent,
                    onClick = { copyAllText() }
                )
            }
        }

        // 4. Floating Save Pill when unlocked & edited
        AnimatedVisibility(
            visible = !editLocked && hasUnsavedChanges,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 18.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xEE141926))
                    .border(1.2.dp, p.accent, CircleShape)
                    .clickable(enabled = !isSaving) { saveFile() }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Icon(
                    imageVector = BrokenIcons.Save,
                    contentDescription = str.save,
                    tint = p.accent,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (isSaving) str.saving else str.save,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = p.accent
                )
            }
        }

        // 5. Unsaved changes dialog on Back
        if (showUnsavedDialog) {
            AlertDialog(
                onDismissRequest = { showUnsavedDialog = false },
                containerColor = Color(0xFF141822),
                titleContentColor = Color.White,
                textContentColor = Color(0xCCFFFFFF),
                title = { Text(str.unsavedChanges, fontWeight = FontWeight.Bold) },
                text = { Text(str.unsavedChangesBody(item.name)) },
                confirmButton = {
                    TextButton(onClick = {
                        showUnsavedDialog = false
                        saveFile { vm.popOverlay() }
                    }) {
                        Text(str.save, color = p.accent, fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { showUnsavedDialog = false }) {
                            Text(str.cancel, color = Color(0x99FFFFFF))
                        }
                        TextButton(onClick = {
                            showUnsavedDialog = false
                            vm.popOverlay()
                        }) {
                            Text(str.discard, color = Color(0xFFE5484D), fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            )
        }
    }
}

@Composable
private fun TextMenuChip(
    icon: ImageVector,
    title: String,
    value: String,
    highlighted: Boolean,
    accentColor: Color,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (highlighted) accentColor.copy(alpha = 0.22f) else Color(0x1EFFFFFF))
            .border(
                width = 1.dp,
                color = if (highlighted) accentColor.copy(alpha = 0.65f) else Color(0x1CFFFFFF),
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (highlighted) accentColor else Color.White,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (value.isNotEmpty()) {
            Text(
                text = value,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                color = if (highlighted) accentColor else Color(0xB3FFFFFF),
                maxLines = 1
            )
        }
    }
}
