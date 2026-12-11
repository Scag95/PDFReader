package com.pdfcraft.mobile.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.model.OpenPdfDocument
import com.pdfcraft.mobile.model.PageOrganizeItem
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.nativebridge.PdfPageSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrganizePagesScreen(
    document: OpenPdfDocument,
    onBack: () -> Unit,
    onSaveReorganized: (List<PageOrganizeItem>) -> Unit,
    onExtractSelected: (List<PageOrganizeItem>) -> Unit
) {
    var items by remember(document.handle) {
        mutableStateOf(
            (0 until document.pageCount).map { idx ->
                PageOrganizeItem(id = idx, originalIndex = idx, extraRotationDeg = 0)
            }
        )
    }
    var selectedIds by remember(document.handle) { mutableStateOf(setOf<Int>()) }

    val thumbCache = remember(document.handle) {
        object : LruCache<Int, Bitmap>(48) {}
    }

    val hasSelection = selectedIds.isNotEmpty()
    val singleSelectedIndex = if (selectedIds.size == 1) {
        items.indexOfFirst { it.id in selectedIds }
    } else -1

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (hasSelection) stringResource(R.string.org_selected, selectedIds.size) else stringResource(R.string.edit_organize_pages),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = pluralStringResource(R.plurals.org_total, items.size, items.size),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = {
                        selectedIds = if (selectedIds.size == items.size) {
                            emptySet()
                        } else {
                            items.map { it.id }.toSet()
                        }
                    }) {
                        Icon(Icons.Default.SelectAll, contentDescription = stringResource(R.string.org_select_all_cd))
                    }
                    TextButton(
                        onClick = { onSaveReorganized(items) },
                        enabled = items.isNotEmpty()
                    ) {
                        Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text(stringResource(R.string.action_save))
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
                tonalElevation = 4.dp
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OrganizeActionItem(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                        label = stringResource(R.string.org_before),
                        enabled = singleSelectedIndex > 0,
                        onClick = {
                            if (singleSelectedIndex > 0) {
                                val mutable = items.toMutableList()
                                val moved = mutable.removeAt(singleSelectedIndex)
                                mutable.add(singleSelectedIndex - 1, moved)
                                items = mutable
                            }
                        }
                    )
                    OrganizeActionItem(
                        icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        label = stringResource(R.string.org_after),
                        enabled = singleSelectedIndex in 0 until (items.size - 1),
                        onClick = {
                            if (singleSelectedIndex in 0 until (items.size - 1)) {
                                val mutable = items.toMutableList()
                                val moved = mutable.removeAt(singleSelectedIndex)
                                mutable.add(singleSelectedIndex + 1, moved)
                                items = mutable
                            }
                        }
                    )
                    OrganizeActionItem(
                        icon = Icons.AutoMirrored.Filled.RotateRight,
                        label = stringResource(R.string.org_rotate),
                        enabled = hasSelection,
                        onClick = {
                            items = items.map { item ->
                                if (item.id in selectedIds) {
                                    item.copy(extraRotationDeg = (item.extraRotationDeg + 90) % 360)
                                } else item
                            }
                        }
                    )
                    OrganizeActionItem(
                        icon = Icons.Default.ContentCut,
                        label = stringResource(R.string.org_extract),
                        enabled = hasSelection,
                        onClick = {
                            val selected = items.filter { it.id in selectedIds }
                            if (selected.isNotEmpty()) {
                                onExtractSelected(selected)
                            }
                        }
                    )
                    OrganizeActionItem(
                        icon = Icons.Default.Delete,
                        label = stringResource(R.string.action_delete),
                        enabled = hasSelection && selectedIds.size < items.size,
                        onClick = {
                            items = items.filterNot { it.id in selectedIds }
                            selectedIds = emptySet()
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 136.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(items, key = { _, item -> item.id }) { displayIdx, item ->
                val isSelected = item.id in selectedIds
                val pageSize = document.pageSizes.getOrElse(item.originalIndex) { PdfPageSize(595f, 842f) }
                PageThumbnailCard(
                    handle = document.handle,
                    item = item,
                    displayNumber = displayIdx + 1,
                    pageSize = pageSize,
                    selected = isSelected,
                    thumbCache = thumbCache,
                    onToggleSelect = {
                        selectedIds = if (isSelected) selectedIds - item.id else selectedIds + item.id
                    }
                )
            }
        }
    }
}

@Composable
private fun OrganizeActionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = tint)
    }
}

@Composable
internal fun PageThumbnailCard(
    handle: Long,
    item: PageOrganizeItem,
    displayNumber: Int,
    pageSize: PdfPageSize,
    selected: Boolean,
    thumbCache: LruCache<Int, Bitmap>,
    onToggleSelect: () -> Unit
) {
    var thumb by remember(handle, item.originalIndex) { mutableStateOf(thumbCache.get(item.originalIndex)) }

    LaunchedEffect(handle, item.originalIndex) {
        if (thumb == null) {
            val bmp = withContext(Dispatchers.IO) {
                val scale = (260f / pageSize.widthPt.coerceAtLeast(1f)).coerceIn(0.15f, 1.0f)
                PdfCraftBridge.renderPage(handle, item.originalIndex, scale, preview = true)
            }
            if (bmp != null) {
                thumbCache.put(item.originalIndex, bmp)
                thumb = bmp
            }
        }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleSelect),
        shape = RoundedCornerShape(10.dp),
        border = if (selected) BorderStroke(2.5.dp, MaterialTheme.colorScheme.primary) else null,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 4.dp else 1.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.75f)
                    .background(Color.White, RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center
            ) {
                val bmp = thumb
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = stringResource(R.string.org_thumb_cd, displayNumber),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(rotationZ = item.extraRotationDeg.toFloat())
                    )
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                }

                if (selected) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(24.dp)
                            .background(MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = stringResource(R.string.org_selected_cd),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                text = if (item.extraRotationDeg != 0) "$displayNumber (${item.extraRotationDeg}°)" else "$displayNumber",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
