package com.pdfcraft.mobile.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.annotation.StringRes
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.model.RecentPdfEntry
import com.pdfcraft.mobile.ui.tools.TonalIcon
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.OutputStore
import com.pdfcraft.mobile.util.OutputSummary
import com.pdfcraft.mobile.util.dedupeRecents
import com.pdfcraft.mobile.util.PdfFileHelper
import com.pdfcraft.mobile.util.UriActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class FileItem(
    val name: String,
    val sizeBytes: Long,
    val mimeType: String,
    val dateMillis: Long,
    val output: OutputEntry?,
    val recent: RecentPdfEntry?
) {
    val isImage get() = mimeType.startsWith("image/")
    val itemId get() = output?.uri?.toString() ?: recent!!.filePath
}

private enum class TypeFilter(@StringRes val labelRes: Int) { ALL(R.string.files_filter_all), PDF(R.string.file_kind_pdf), IMAGES(R.string.files_filter_images) }
private enum class SortBy(@StringRes val labelRes: Int) { DATE(R.string.files_sort_date), NAME(R.string.files_sort_name) }

/** Archivos: tool outputs (Download/PDFReader) plus recently opened PDFs. */
@Composable
fun FilesScreen(
    recents: List<RecentPdfEntry>,
    onOpenRecent: (RecentPdfEntry) -> Unit,
    onOpenOutput: (OutputEntry) -> Unit,
    onRecentsChanged: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var outputs by remember { mutableStateOf<List<OutputEntry>>(emptyList()) }
    var reload by remember { mutableIntStateOf(0) }
    var filter by remember { mutableStateOf(TypeFilter.ALL) }
    var sort by remember { mutableStateOf(SortBy.DATE) }
    var sortMenu by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<FileItem?>(null) }

    LaunchedEffect(reload) {
        outputs = withContext(Dispatchers.IO) { OutputStore.list(context) }
    }

    val items = remember(outputs, recents, filter, sort) {
        val all = outputs.map { FileItem(it.name, it.sizeBytes, it.mimeType, it.dateMillis, it, null) } +
            dedupeRecents(outputs.map { OutputSummary(it.name, it.sizeBytes) }, recents).map { FileItem(it.displayName, it.fileSizeBytes, "application/pdf", it.openedAtMillis, null, it) }
        all.filter {
            when (filter) {
                TypeFilter.ALL -> true
                TypeFilter.PDF -> it.mimeType == "application/pdf"
                TypeFilter.IMAGES -> it.isImage
            }
        }.let { l ->
            if (sort == SortBy.DATE) l.sortedByDescending { it.dateMillis }
            else l.sortedBy { it.name.lowercase() }
        }
    }

    fun open(item: FileItem) {
        val out = item.output
        val rec = item.recent
        when {
            rec != null -> onOpenRecent(rec)
            out != null && out.isPdf -> onOpenOutput(out)
            out != null -> UriActions.openWith(context, out.uri, item.mimeType)
        }
    }

    fun uriOf(item: FileItem) = item.output?.uri ?: FileProvider.getUriForFile(
        context, "${context.packageName}.fileprovider", File(item.recent!!.filePath)
    )

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, top = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                stringResource(R.string.tab_files), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Box {
                IconButton(onClick = { sortMenu = true }) { Icon(Icons.Default.Sort, contentDescription = stringResource(R.string.files_sort)) }
                DropdownMenu(sortMenu, { sortMenu = false }) {
                    SortBy.entries.forEach { s ->
                        DropdownMenuItem(
                            text = { Text(stringResource(s.labelRes) + if (s == sort) " ✓" else "") },
                            onClick = { sort = s; sortMenu = false }
                        )
                    }
                }
            }
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(TypeFilter.entries) { f -> FilterChip(filter == f, { filter = f }, label = { Text(stringResource(f.labelRes)) }) }
        }

        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    stringResource(R.string.files_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(items, key = { it.itemId }) { item ->
                    var menu by remember { mutableStateOf(false) }
                    val locale = context.resources.configuration.locales[0]
                    val date = remember(item.dateMillis, locale) {
                        SimpleDateFormat("dd MMM yyyy, HH:mm", locale).format(Date(item.dateMillis))
                    }
                    val cs = MaterialTheme.colorScheme
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                            .background(cs.surfaceContainer)
                            .clickable { open(item) }
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TonalIcon(
                            if (item.isImage) Icons.Default.Image else Icons.Default.Description, 44,
                            if (item.isImage) cs.tertiaryContainer else cs.primaryContainer,
                            if (item.isImage) cs.onTertiaryContainer else cs.onPrimaryContainer
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                listOfNotNull(
                                    if (item.isImage) stringResource(R.string.file_kind_image) else stringResource(R.string.file_kind_pdf),
                                    PdfFileHelper.formatFileSize(item.sizeBytes).ifEmpty { null },
                                    date
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = cs.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = stringResource(R.string.more_options)) }
                            DropdownMenu(menu, { menu = false }) {
                                DropdownMenuItem(text = { Text(stringResource(R.string.action_share)) }, onClick = {
                                    menu = false
                                    UriActions.share(context, uriOf(item), item.mimeType)
                                })
                                DropdownMenuItem(text = { Text(stringResource(R.string.action_open_with)) }, onClick = {
                                    menu = false
                                    UriActions.openWith(context, uriOf(item), item.mimeType)
                                })
                                DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = {
                                    menu = false
                                    toDelete = item
                                })
                            }
                        }
                    }
                }
            }
        }
    }

    toDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.files_delete_title)) },
            text = { Text(stringResource(R.string.files_delete_confirm, item.name)) },
            confirmButton = {
                TextButton(onClick = {
                    toDelete = null
                    scope.launch {
                        val ok = withContext(Dispatchers.IO) {
                            val out = item.output
                            if (out != null) OutputStore.delete(context, out)
                            else File(item.recent!!.filePath).delete()
                        }
                        if (!ok) Toast.makeText(context, context.getString(R.string.files_delete_failed), Toast.LENGTH_LONG).show()
                        reload++
                        onRecentsChanged()
                    }
                }) { Text(stringResource(R.string.action_delete)) }
            },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.action_cancel)) } }
        )
    }
}
