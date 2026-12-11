package com.pdfcraft.mobile.ui.reader

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropPortrait
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FindInPage
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.reader.ReaderLayout
import com.pdfcraft.mobile.reader.ReadingMode
import com.pdfcraft.mobile.reader.bookmarksSubtitle
import com.pdfcraft.mobile.reader.formatBytes
import com.pdfcraft.mobile.reader.locationLabel
import com.pdfcraft.mobile.reader.metadataValue
import com.pdfcraft.mobile.reader.pagesLabel
import com.pdfcraft.mobile.util.AppText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** "Más opciones" sheet of the reader. Every action closes the sheet first (via [onDismiss]). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderMenuSheet(
    file: File,
    fileName: String,
    pageCount: Int,
    mode: ReadingMode,
    layout: ReaderLayout,
    bookmarkCount: Int,
    onDismiss: () -> Unit,
    onChooseMode: (ReadingMode) -> Unit,
    onChooseLayout: (ReaderLayout) -> Unit,
    onThumbnails: () -> Unit,
    onOutline: () -> Unit,
    onBookmarks: () -> Unit,
    onGoToPage: () -> Unit,
    onShare: () -> Unit,
    onOpenWith: () -> Unit,
    onDownload: () -> Unit
) {
    var showProps by remember { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Default.PictureAsPdf, contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp)
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        fileName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        pagesLabel(pageCount), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close)) }
            }

            SectionLabel(stringResource(R.string.menu_reading_mode))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (m in ReadingMode.values()) {
                    ChoiceCard(
                        label = stringResource(m.labelRes),
                        icon = when (m) {
                            ReadingMode.NORMAL -> Icons.Default.WbSunny
                            ReadingMode.NIGHT -> Icons.Default.DarkMode
                            ReadingMode.SEPIA -> Icons.Default.AutoAwesome
                        },
                        selected = m == mode,
                        onClick = { onChooseMode(m) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            SectionLabel(stringResource(R.string.menu_layout))
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                for (l in ReaderLayout.values()) {
                    ChoiceCard(
                        label = stringResource(l.labelRes),
                        icon = if (l == ReaderLayout.CONTINUOUS) Icons.Default.ViewAgenda else Icons.Default.CropPortrait,
                        selected = l == layout,
                        onClick = { onChooseLayout(l) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(6.dp))
            MenuRow(Icons.Default.GridView, Tile.PRIMARY, stringResource(R.string.menu_thumbnails), stringResource(R.string.menu_thumbnails_sub), onThumbnails)
            MenuRow(Icons.Default.MenuBook, Tile.TERTIARY, stringResource(R.string.menu_outline), stringResource(R.string.menu_outline_sub), onOutline)
            MenuRow(Icons.Default.Bookmarks, Tile.SECONDARY, stringResource(R.string.menu_bookmarks), bookmarksSubtitle(bookmarkCount, AppText), onBookmarks)
            MenuRow(Icons.Default.FindInPage, Tile.PRIMARY, stringResource(R.string.menu_goto), stringResource(R.string.menu_goto_sub), onGoToPage)
            Spacer(Modifier.height(6.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(6.dp))
            MenuRow(Icons.Default.Share, Tile.TERTIARY, stringResource(R.string.action_share), stringResource(R.string.menu_share_sub), onShare)
            MenuRow(Icons.Default.OpenInNew, Tile.SECONDARY, stringResource(R.string.menu_open_with), stringResource(R.string.menu_open_with_sub), onOpenWith)
            MenuRow(Icons.Default.Download, Tile.PRIMARY, stringResource(R.string.menu_download), stringResource(R.string.menu_download_sub, stringResource(R.string.save_location)), onDownload)
            MenuRow(
                Icons.Default.Info, Tile.TERTIARY, stringResource(R.string.menu_properties), stringResource(R.string.menu_properties_sub)
            ) { showProps = true }
        }
    }
    if (showProps) {
        FilePropertiesDialog(file, fileName, pageCount) { showProps = false }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp)
    )
}

@Composable
private fun ChoiceCard(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = if (selected) scheme.primaryContainer else scheme.surfaceVariant,
        contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurfaceVariant,
        border = if (selected) BorderStroke(2.dp, scheme.primary) else null,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(24.dp))
            Text(
                label, style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
            )
        }
    }
}

private enum class Tile { PRIMARY, SECONDARY, TERTIARY }

@Composable
private fun MenuRow(icon: ImageVector, tile: Tile, title: String, subtitle: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (tile) {
        Tile.PRIMARY -> scheme.primaryContainer to scheme.onPrimaryContainer
        Tile.SECONDARY -> scheme.secondaryContainer to scheme.onSecondaryContainer
        Tile.TERTIARY -> scheme.tertiaryContainer to scheme.onTertiaryContainer
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(shape = RoundedCornerShape(14.dp), color = bg, modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FilePropertiesDialog(file: File, fileName: String, pageCount: Int, onDismiss: () -> Unit) {
    // Title/author come from the PDF's metadata when present; absent or unreadable -> not shown.
    var metadata by remember(file) { mutableStateOf<String?>(null) }
    LaunchedEffect(file) {
        metadata = try {
            withContext(Dispatchers.IO) { PdfCraftBridge.getMetadata(file.absolutePath, null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    val context = LocalContext.current
    val appDirs = remember(context) {
        listOfNotNull(context.filesDir?.parentFile?.absolutePath, context.dataDir?.absolutePath, context.externalCacheDir?.parentFile?.absolutePath)
    }
    val externalRoot = remember { android.os.Environment.getExternalStorageDirectory()?.absolutePath }
    val locale = context.resources.configuration.locales[0]
    val rows = buildList {
        add(stringResource(R.string.prop_name) to fileName)
        add(stringResource(R.string.prop_size) to formatBytes(file.length(), AppText))
        add(stringResource(R.string.prop_pages) to pageCount.toString())
        add(stringResource(R.string.prop_location) to locationLabel(file.absolutePath, appDirs, externalRoot, AppText))
        if (file.lastModified() > 0L) {
            add(stringResource(R.string.prop_modified) to DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale).format(Date(file.lastModified())))
        }
        metadataValue(metadata, "Title")?.let { add(stringResource(R.string.prop_title) to it) }
        metadataValue(metadata, "Author")?.let { add(stringResource(R.string.prop_author) to it) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.menu_properties)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for ((k, v) in rows) {
                    Column {
                        Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(v, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } }
    )
}
