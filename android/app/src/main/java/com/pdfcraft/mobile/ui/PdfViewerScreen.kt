package com.pdfcraft.mobile.ui

import android.graphics.Bitmap
import android.util.LruCache
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.model.OpenPdfDocument
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import com.pdfcraft.mobile.nativebridge.PdfTextSelection
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    document: OpenPdfDocument,
    onBack: () -> Unit,
    onSaveCopy: () -> Unit,
    onShare: () -> Unit,
    onOpenOrganize: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    var barsVisible by remember(document.handle) { mutableStateOf(true) }
    var zoom by remember(document.handle) { mutableFloatStateOf(1f) }
    var offsetX by remember(document.handle) { mutableFloatStateOf(0f) }
    var offsetY by remember(document.handle) { mutableFloatStateOf(0f) }
    var showJumpDialog by remember { mutableStateOf(false) }

    // Text selection & copy state
    var selectedSpan by remember(document.handle) { mutableStateOf<PdfTextSelection?>(null) }
    var isDraggingHandle by remember(document.handle) { mutableStateOf(false) }
    var textSheetPage by remember(document.handle) { mutableStateOf<Int?>(null) }
    var textSheetContent by remember(document.handle) { mutableStateOf<String?>(null) }

    // Search state
    var searchOpen by remember(document.handle) { mutableStateOf(false) }
    var searchQuery by remember(document.handle) { mutableStateOf("") }
    var searchMatches by remember(document.handle) { mutableStateOf<List<Int>>(emptyList()) }
    var searchMatchPos by remember(document.handle) { mutableIntStateOf(0) }
    var isSearching by remember(document.handle) { mutableStateOf(false) }

    val currentPage by remember {
        derivedStateOf { (listState.firstVisibleItemIndex + 1).coerceIn(1, document.pageCount.coerceAtLeast(1)) }
    }

    val bitmapCache = remember(document.handle) {
        object : LruCache<Int, Bitmap>(16) {}
    }

    fun runSearch() {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            searchMatches = emptyList()
            return
        }
        scope.launch {
            isSearching = true
            val found = withContext(Dispatchers.IO) {
                PdfCraftBridge.searchPages(document.handle, q)
            }
            isSearching = false
            searchMatches = found
            searchMatchPos = 0
            if (found.isNotEmpty()) {
                listState.scrollToItem(found[0])
            } else {
                Toast.makeText(context, "Sin coincidencias para \"$q\"", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun openPageTextSheet(pageIndex: Int) {
        textSheetPage = pageIndex
        textSheetContent = null
        scope.launch {
            val txt = withContext(Dispatchers.IO) {
                PdfCraftBridge.pageText(document.handle, pageIndex)
            }
            textSheetContent = txt.ifBlank { "Esta página no contiene texto seleccionable (puede ser una imagen escaneada)." }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // FULL-BLEED PDF READING CANVAS (respects status & nav bars so pages never overlap notifications)
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .clipToBounds()
                .pointerInput(document.handle) {
                    detectTransformGestures { _, pan, gestureZoom, _ ->
                        val newZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                        zoom = newZoom
                        if (newZoom > 1f) {
                            val maxOffsetX = (size.width * (newZoom - 1f)) / 2f
                            val maxOffsetY = (size.height * (newZoom - 1f)) / 2f
                            offsetX = (offsetX + pan.x).coerceIn(-maxOffsetX, maxOffsetX)
                            offsetY = (offsetY + pan.y).coerceIn(-maxOffsetY, maxOffsetY)
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                }
        ) {
            val density = LocalDensity.current
            val targetWidthPx = with(density) { (maxWidth - 12.dp).toPx() }.coerceAtLeast(360f)

            LazyColumn(
                state = listState,
                userScrollEnabled = zoom <= 1.05f && !isDraggingHandle,
                contentPadding = PaddingValues(
                    top = if (barsVisible) 60.dp else 6.dp,
                    bottom = if (barsVisible) 68.dp else 8.dp,
                    start = 6.dp,
                    end = 6.dp
                ),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = zoom,
                        scaleY = zoom,
                        translationX = offsetX,
                        translationY = offsetY
                    )
            ) {
                items(
                    count = document.pageCount,
                    key = { idx -> "${document.handle}_$idx" }
                ) { pageIndex ->
                    val pageSize = document.pageSizes.getOrElse(pageIndex) { PdfPageSize(595f, 842f) }
                    PdfPageCard(
                        handle = document.handle,
                        pageIndex = pageIndex,
                        pageSize = pageSize,
                        targetWidthPx = targetWidthPx,
                        bitmapCache = bitmapCache,
                        selection = selectedSpan?.takeIf { it.pageIndex == pageIndex },
                        onSingleTap = {
                            if (selectedSpan != null) {
                                selectedSpan = null
                            } else {
                                barsVisible = !barsVisible
                            }
                        },
                        onDoubleTap = {
                            if (zoom > 1.05f) {
                                zoom = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                zoom = 2f
                            }
                        },
                        onLongPressPdfPt = { xPt, yPt ->
                            scope.launch {
                                val sel = withContext(Dispatchers.IO) {
                                    PdfCraftBridge.selectWordAt(document.handle, pageIndex, xPt, yPt)
                                }
                                if (sel != null) {
                                    selectedSpan = sel
                                } else {
                                    Toast.makeText(context, "Sin texto seleccionable en este punto", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onUpdateSelection = { anchorGlyph, dragXPt, dragYPt ->
                            val updated = PdfCraftBridge.updateSelection(
                                document.handle,
                                pageIndex,
                                anchorGlyph,
                                dragXPt,
                                dragYPt
                            )
                            if (updated != null) {
                                selectedSpan = updated
                            }
                        },
                        onDraggingHandleChange = { dragging ->
                            isDraggingHandle = dragging
                        }
                    )
                }
            }
        }

        // MINIMAL TOP BAR (← | 🔍 💾 ↗) — NO TITLE CLUTTER, HIDES ON TAP
        AnimatedVisibility(
            visible = barsVisible || searchOpen,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.95f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 3.dp,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.statusBarsPadding()) {
                    if (searchOpen) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = {
                                searchOpen = false
                                searchQuery = ""
                                searchMatches = emptyList()
                            }) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cerrar búsqueda")
                            }
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Buscar texto en el PDF…") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                                modifier = Modifier.weight(1f)
                            )
                            if (isSearching) {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .padding(horizontal = 10.dp)
                                        .size(20.dp),
                                    strokeWidth = 2.dp
                                )
                            } else if (searchMatches.isNotEmpty()) {
                                Text(
                                    text = "${searchMatchPos + 1}/${searchMatches.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 6.dp)
                                )
                                IconButton(onClick = {
                                    searchMatchPos = (searchMatchPos - 1 + searchMatches.size) % searchMatches.size
                                    scope.launch { listState.scrollToItem(searchMatches[searchMatchPos]) }
                                }) {
                                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Anterior")
                                }
                                IconButton(onClick = {
                                    searchMatchPos = (searchMatchPos + 1) % searchMatches.size
                                    scope.launch { listState.scrollToItem(searchMatches[searchMatchPos]) }
                                }) {
                                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Siguiente")
                                }
                            } else {
                                IconButton(onClick = { runSearch() }) {
                                    Icon(Icons.Default.Search, contentDescription = "Buscar")
                                }
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { searchOpen = true }) {
                                    Icon(Icons.Default.Search, contentDescription = "Buscar")
                                }
                                IconButton(onClick = onSaveCopy) {
                                    Icon(Icons.Default.Save, contentDescription = "Guardar")
                                }
                                IconButton(onClick = onShare) {
                                    Icon(Icons.Default.Share, contentDescription = "Compartir")
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
            }
        }

        // FLOATING COPY BAR WHEN TEXT IS LONG-PRESSED
        val span = selectedSpan
        AnimatedVisibility(
            visible = span != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (barsVisible) 74.dp else 20.dp)
        ) {
            if (span != null) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Color(0xFF17181D),
                    contentColor = Color.White,
                    shadowElevation = 8.dp
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(span.text))
                            selectedSpan = null
                            Toast.makeText(context, "Texto copiado", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copiar", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        TextButton(onClick = {
                            val pageIdx = span.pageIndex
                            selectedSpan = null
                            openPageTextSheet(pageIdx)
                        }) {
                            Icon(Icons.Default.Description, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Texto página", color = Color.White, fontWeight = FontWeight.SemiBold)
                        }
                        IconButton(onClick = { selectedSpan = null }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Cerrar", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // ANCHORED BOTTOM BAR (3 / 14 | − 100% + | ⊞ Organizar) — HIDES ON TAP
        AnimatedVisibility(
            visible = barsVisible,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                contentColor = MaterialTheme.colorScheme.onSurface,
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.navigationBarsPadding()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { showJumpDialog = true }
                        ) {
                            Text(
                                text = "$currentPage / ${document.pageCount}",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = {
                                zoom = (zoom - 0.25f).coerceAtLeast(1f)
                                if (zoom == 1f) {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }) {
                                Icon(Icons.Default.ZoomOut, contentDescription = "Alejar")
                            }
                            Text(
                                text = "${(zoom * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clickable {
                                        zoom = 1f
                                        offsetX = 0f
                                        offsetY = 0f
                                    }
                                    .padding(horizontal = 4.dp)
                            )
                            IconButton(onClick = {
                                zoom = (zoom + 0.25f).coerceAtMost(4f)
                            }) {
                                Icon(Icons.Default.ZoomIn, contentDescription = "Acercar")
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.clickable(onClick = onOpenOrganize)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    Icons.Default.GridView,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Organizar",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showJumpDialog) {
        JumpToPageDialog(
            currentPage = currentPage,
            pageCount = document.pageCount,
            onDismiss = { showJumpDialog = false },
            onJump = { pageOneBased ->
                showJumpDialog = false
                scope.launch {
                    listState.scrollToItem((pageOneBased - 1).coerceIn(0, document.pageCount - 1))
                }
            }
        )
    }

    val sheetPage = textSheetPage
    if (sheetPage != null) {
        ModalBottomSheet(
            onDismissRequest = { textSheetPage = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Texto · Página ${sheetPage + 1}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    val content = textSheetContent
                    if (!content.isNullOrBlank()) {
                        TextButton(onClick = {
                            clipboard.setText(AnnotatedString(content))
                            Toast.makeText(context, "Texto de la página copiado", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copiar todo")
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                val content = textSheetContent
                if (content == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    SelectionContainer {
                        Text(
                            text = content,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 12.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfPageCard(
    handle: Long,
    pageIndex: Int,
    pageSize: PdfPageSize,
    targetWidthPx: Float,
    bitmapCache: LruCache<Int, Bitmap>,
    selection: PdfTextSelection?,
    onSingleTap: () -> Unit,
    onDoubleTap: () -> Unit,
    onLongPressPdfPt: (Float, Float) -> Unit,
    onUpdateSelection: (anchorGlyph: Int, dragXPt: Float, dragYPt: Float) -> Unit,
    onDraggingHandleChange: (Boolean) -> Unit
) {
    val ratio = (pageSize.widthPt / pageSize.heightPt.coerceAtLeast(1f)).coerceIn(0.3f, 3.5f)
    var bitmap by remember(handle, pageIndex) { mutableStateOf(bitmapCache.get(pageIndex)) }
    var cardSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    val handleTouchPx = with(density) { 44.dp.toPx() }
    val currentSelection by rememberUpdatedState(selection)
    val currentCardSize by rememberUpdatedState(cardSize)
    val currentOnUpdate by rememberUpdatedState(onUpdateSelection)
    val currentOnDraggingChange by rememberUpdatedState(onDraggingHandleChange)

    LaunchedEffect(handle, pageIndex, targetWidthPx) {
        if (bitmap == null) {
            val rendered = withContext(Dispatchers.IO) {
                val scale = ((targetWidthPx * 1.5f) / pageSize.widthPt.coerceAtLeast(1f)).coerceIn(0.5f, 3.0f)
                PdfCraftBridge.renderPage(handle, pageIndex, scale, preview = false)
            }
            if (rendered != null) {
                bitmapCache.put(pageIndex, rendered)
                bitmap = rendered
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
            .onSizeChanged { cardSize = it }
            .shadow(2.dp, RoundedCornerShape(4.dp))
            .background(Color.White)
            .pointerInput(handle, pageIndex, pageSize) {
                detectTapGestures(
                    onTap = { onSingleTap() },
                    onDoubleTap = { onDoubleTap() },
                    onLongPress = { offset ->
                        if (size.width > 0 && size.height > 0) {
                            val xPt = (offset.x / size.width.toFloat()) * pageSize.widthPt
                            val yPt = (offset.y / size.height.toFloat()) * pageSize.heightPt
                            onLongPressPdfPt(xPt, yPt)
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Página ${pageIndex + 1}",
                contentScale = ContentScale.FillBounds,
                modifier = Modifier.fillMaxSize()
            )
            if (selection != null && selection.rects.isNotEmpty() && cardSize.width > 0 && cardSize.height > 0) {
                val sx = cardSize.width.toFloat() / pageSize.widthPt.coerceAtLeast(1f)
                val sy = cardSize.height.toFloat() / pageSize.heightPt.coerceAtLeast(1f)
                val firstRect = selection.rects.first()
                val lastRect = selection.rects.last()

                Canvas(modifier = Modifier.fillMaxSize()) {
                    for (r in selection.rects) {
                        drawRect(
                            color = Color(0x442563EB),
                            topLeft = Offset(r.x0 * sx, r.y0 * sy),
                            size = Size((r.x1 - r.x0) * sx, (r.y1 - r.y0) * sy)
                        )
                    }
                    // Crisp vertical selection edge pins
                    drawRect(
                        color = Color(0xFF2563EB),
                        topLeft = Offset(firstRect.x0 * sx - 1.5f, firstRect.y0 * sy),
                        size = Size(3f, (firstRect.y1 - firstRect.y0) * sy)
                    )
                    drawRect(
                        color = Color(0xFF2563EB),
                        topLeft = Offset(lastRect.x1 * sx - 1.5f, lastRect.y0 * sy),
                        size = Size(3f, (lastRect.y1 - lastRect.y0) * sy)
                    )
                }

                // Start draggable selection handle
                SelectionHandle(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset {
                            IntOffset(
                                x = (firstRect.x0 * sx - handleTouchPx / 2f).roundToInt(),
                                y = (firstRect.y1 * sy - handleTouchPx * 0.25f).roundToInt()
                            )
                        }
                        .size(44.dp)
                        .pointerInput(handle, pageIndex, "start") {
                            var anchor = 0
                            var dragX = 0f
                            var dragY = 0f
                            detectDragGestures(
                                onDragStart = {
                                    val sel = currentSelection ?: return@detectDragGestures
                                    val cs = currentCardSize
                                    val curSx = cs.width.toFloat() / pageSize.widthPt.coerceAtLeast(1f)
                                    val curSy = cs.height.toFloat() / pageSize.heightPt.coerceAtLeast(1f)
                                    val r = sel.rects.first()
                                    anchor = sel.endGlyph
                                    dragX = r.x0 * curSx
                                    dragY = ((r.y0 + r.y1) / 2f) * curSy
                                    currentOnDraggingChange(true)
                                },
                                onDragEnd = { currentOnDraggingChange(false) },
                                onDragCancel = { currentOnDraggingChange(false) },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val cs = currentCardSize
                                    if (cs.width > 0 && cs.height > 0) {
                                        dragX = (dragX + dragAmount.x).coerceIn(0f, cs.width.toFloat())
                                        dragY = (dragY + dragAmount.y).coerceIn(0f, cs.height.toFloat())
                                        val xPt = (dragX / cs.width.toFloat()) * pageSize.widthPt
                                        val yPt = (dragY / cs.height.toFloat()) * pageSize.heightPt
                                        currentOnUpdate(anchor, xPt, yPt)
                                    }
                                }
                            )
                        }
                )

                // End draggable selection handle
                SelectionHandle(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .offset {
                            IntOffset(
                                x = (lastRect.x1 * sx - handleTouchPx / 2f).roundToInt(),
                                y = (lastRect.y1 * sy - handleTouchPx * 0.25f).roundToInt()
                            )
                        }
                        .size(44.dp)
                        .pointerInput(handle, pageIndex, "end") {
                            var anchor = 0
                            var dragX = 0f
                            var dragY = 0f
                            detectDragGestures(
                                onDragStart = {
                                    val sel = currentSelection ?: return@detectDragGestures
                                    val cs = currentCardSize
                                    val curSx = cs.width.toFloat() / pageSize.widthPt.coerceAtLeast(1f)
                                    val curSy = cs.height.toFloat() / pageSize.heightPt.coerceAtLeast(1f)
                                    val r = sel.rects.last()
                                    anchor = sel.startGlyph
                                    dragX = r.x1 * curSx
                                    dragY = ((r.y0 + r.y1) / 2f) * curSy
                                    currentOnDraggingChange(true)
                                },
                                onDragEnd = { currentOnDraggingChange(false) },
                                onDragCancel = { currentOnDraggingChange(false) },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val cs = currentCardSize
                                    if (cs.width > 0 && cs.height > 0) {
                                        dragX = (dragX + dragAmount.x).coerceIn(0f, cs.width.toFloat())
                                        dragY = (dragY + dragAmount.y).coerceIn(0f, cs.height.toFloat())
                                        val xPt = (dragX / cs.width.toFloat()) * pageSize.widthPt
                                        val yPt = (dragY / cs.height.toFloat()) * pageSize.heightPt
                                        currentOnUpdate(anchor, xPt, yPt)
                                    }
                                }
                            )
                        }
                )
            }
        } else {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
        }
    }
}

@Composable
private fun SelectionHandle(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height * 0.45f
        val radius = 10.dp.toPx()
        // Outer white ring for visibility on any background
        drawCircle(
            color = Color.White,
            radius = radius + 2.dp.toPx(),
            center = Offset(cx, cy)
        )
        // Blue handle knob
        drawCircle(
            color = Color(0xFF2563EB),
            radius = radius,
            center = Offset(cx, cy)
        )
    }
}

@Composable
private fun JumpToPageDialog(
    currentPage: Int,
    pageCount: Int,
    onDismiss: () -> Unit,
    onJump: (Int) -> Unit
) {
    var input by remember { mutableStateOf(currentPage.toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ir a página") },
        text = {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.filter(Char::isDigit) },
                label = { Text("Número de página (1 - $pageCount)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        },
        confirmButton = {
            TextButton(onClick = {
                val target = input.toIntOrNull()
                if (target != null && target in 1..pageCount) {
                    onJump(target)
                }
            }) {
                Text("Ir")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
