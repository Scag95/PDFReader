package com.pdfcraft.mobile.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.model.RecentPdfEntry
import com.pdfcraft.mobile.ui.tools.TonalIcon
import com.pdfcraft.mobile.ui.tools.ToolCatalog
import com.pdfcraft.mobile.ui.tools.ToolCategory
import com.pdfcraft.mobile.ui.tools.ToolDef
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.PdfFileHelper

/** Inicio: search bar, "Seguir leyendo" carousel and one tool carousel per category. */
@Composable
fun HomeScreen(
    recents: List<RecentPdfEntry>,
    onOpenRecent: (RecentPdfEntry) -> Unit,
    onToolClick: (ToolDef) -> Unit,
    onSeeAllTools: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val q = query.trim()
    val filteredRecents = remember(recents, q) {
        if (q.isEmpty()) recents else recents.filter { it.displayName.contains(q, ignoreCase = true) }
    }
    val filteredTools = remember(q) { if (q.isEmpty()) emptyList() else ToolCatalog.search(q, null, AppText) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(
                modifier = Modifier.padding(start = 20.dp, top = 16.dp, end = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Book mark, tinted like the title (the title text already names the app).
                Image(
                    painterResource(R.drawable.logo_mark), contentDescription = null,
                    modifier = Modifier.height(30.dp),
                    colorFilter = ColorFilter.tint(LocalContentColor.current)
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    stringResource(R.string.app_brand),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        item {
            SearchField(query, { query = it }, stringResource(R.string.home_search),
                Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }

        if (q.isNotEmpty()) {
            if (filteredRecents.isEmpty() && filteredTools.isEmpty()) {
                item {
                    Text(stringResource(R.string.home_no_results, query), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(20.dp))
                }
            }
            if (filteredRecents.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.tab_files)) }
                item { RecentCarousel(filteredRecents, onOpenRecent) }
            }
            if (filteredTools.isNotEmpty()) {
                item { SectionTitle(stringResource(R.string.tab_tools)) }
                item { ToolCarousel(filteredTools, onToolClick) }
            }
            return@LazyColumn
        }

        item { SectionTitle(stringResource(R.string.home_continue)) }
        if (recents.isEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer).padding(20.dp)
                ) {
                    Text(stringResource(R.string.home_empty_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        stringResource(R.string.home_empty_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            item { RecentCarousel(recents, onOpenRecent) }
        }

        ToolCategory.entries.forEach { cat ->
            item(key = cat.name) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(stringResource(cat.labelRes), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f))
                        TextButton(onClick = onSeeAllTools) { Text(stringResource(R.string.home_see_all)) }
                    }
                    ToolCarousel(ToolCatalog.byCategory(cat), onToolClick)
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
    )
}

@Composable
internal fun SearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    TextField(
        value = value,
        onValueChange = onChange,
        placeholder = { Text(placeholder) },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onChange("") }) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_clear)) }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent,
            unfocusedIndicatorColor = androidx.compose.ui.graphics.Color.Transparent
        ),
        modifier = modifier.fillMaxWidth()
    )
}

@Composable
private fun RecentCarousel(items: List<RecentPdfEntry>, onOpen: (RecentPdfEntry) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(items, key = { it.filePath }) { entry ->
            val thumb = remember(entry.thumbPath) { entry.thumbPath?.let { BitmapFactory.decodeFile(it) } }
            Column(Modifier.width(120.dp).clip(RoundedCornerShape(16.dp)).clickable { onOpen(entry) }) {
                Box(
                    Modifier.size(width = 120.dp, height = 150.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumb != null) {
                        Image(thumb.asImageBitmap(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Icon(Icons.Default.Description, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(entry.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(
                    entry.pageCount.takeIf { it > 0 }?.let { stringResource(R.string.pages_short, it) },
                    PdfFileHelper.formatFileSize(entry.fileSizeBytes).ifEmpty { null }
                ).joinToString(" · ")
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ToolCarousel(tools: List<ToolDef>, onClick: (ToolDef) -> Unit) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(tools, key = { it.id }) { tool ->
            Column(
                Modifier.width(104.dp).clip(RoundedCornerShape(20.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .clickable { onClick(tool) }
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ToolTonalIcon(tool, 44)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(tool.nameRes), style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, minLines = 2)
            }
        }
    }
}

/** Icon square tinted per category using only theme container roles. */
@Composable
internal fun ToolTonalIcon(tool: ToolDef, size: Int = 40) {
    val cs = MaterialTheme.colorScheme
    val (bg, fg) = when (tool.category) {
        ToolCategory.ORGANIZE -> cs.primaryContainer to cs.onPrimaryContainer
        ToolCategory.CONVERT -> cs.tertiaryContainer to cs.onTertiaryContainer
        ToolCategory.EDIT -> cs.secondaryContainer to cs.onSecondaryContainer
        ToolCategory.SECURITY -> cs.surfaceContainerHighest to cs.onSurface
    }
    TonalIcon(tool.icon, size, bg, fg)
}
