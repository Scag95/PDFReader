package com.pdfcraft.mobile.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.model.OpenPdfDocument
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    document: OpenPdfDocument,
    onBack: () -> Unit,
    onShare: () -> Unit,
    onOpenOrganize: () -> Unit
) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var zoom by remember(document.handle) { mutableFloatStateOf(1f) }
    var offsetX by remember(document.handle) { mutableFloatStateOf(0f) }
    var offsetY by remember(document.handle) { mutableFloatStateOf(0f) }
    var showJumpDialog by remember { mutableStateOf(false) }

    val currentPage by remember {
        derivedStateOf { (listState.firstVisibleItemIndex + 1).coerceIn(1, document.pageCount.coerceAtLeast(1)) }
    }

    val bitmapCache = remember(document.handle) {
        object : LruCache<Int, Bitmap>(16) {}
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver")
                    }
                },
                title = {
                    Column {
                        Text(
                            text = document.displayName,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "Página $currentPage de ${document.pageCount}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onOpenOrganize) {
                        Icon(Icons.Default.GridView, contentDescription = "Organizar y extraer")
                    }
                    IconButton(onClick = onShare) {
                        Icon(Icons.Default.Share, contentDescription = "Compartir")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        bottomBar = {
            BottomAppBar(
                containerColor = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { showJumpDialog = true }
                    ) {
                        Text(
                            text = "$currentPage / ${document.pageCount}",
                            style = MaterialTheme.typography.labelLarge,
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

                    TextButton(onClick = onOpenOrganize) {
                        Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Organizar")
                    }
                }
            }
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
                .clipToBounds()
                .pointerInput(document.handle) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (zoom > 1.05f) {
                                zoom = 1f
                                offsetX = 0f
                                offsetY = 0f
                            } else {
                                zoom = 2f
                            }
                        }
                    )
                }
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
            val targetWidthPx = with(density) { (maxWidth - 16.dp).toPx() }.coerceAtLeast(360f)

            LazyColumn(
                state = listState,
                userScrollEnabled = zoom <= 1.05f,
                contentPadding = PaddingValues(vertical = 10.dp, horizontal = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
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
                        bitmapCache = bitmapCache
                    )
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
}

@Composable
private fun PdfPageCard(
    handle: Long,
    pageIndex: Int,
    pageSize: PdfPageSize,
    targetWidthPx: Float,
    bitmapCache: LruCache<Int, Bitmap>
) {
    val ratio = (pageSize.widthPt / pageSize.heightPt.coerceAtLeast(1f)).coerceIn(0.3f, 3.5f)
    var bitmap by remember(handle, pageIndex) { mutableStateOf(bitmapCache.get(pageIndex)) }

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
            .shadow(2.dp, RoundedCornerShape(4.dp))
            .background(Color.White),
        contentAlignment = Alignment.Center
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = "Página ${pageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
        }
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
