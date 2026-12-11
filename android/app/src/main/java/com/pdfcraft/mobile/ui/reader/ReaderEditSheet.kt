package com.pdfcraft.mobile.ui.reader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.reader.pagesLabel
import com.pdfcraft.mobile.ui.tools.ToolCategory
import com.pdfcraft.mobile.ui.tools.ToolDef

/** «Editar» sheet of the reader: every single-PDF tool by category. Callers close it in their callbacks. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderEditSheet(
    fileName: String,
    pageCount: Int,
    groups: List<ReaderEditGroup>,
    onDismiss: () -> Unit,
    onOrganizePages: () -> Unit,
    onTool: (ToolDef) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .navigationBarsPadding().padding(bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Edit, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.cat_edit), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "$fileName · ${pagesLabel(pageCount)}", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.action_close)) }
            }
            for (group in groups) {
                Text(
                    stringResource(group.category.labelRes), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 6.dp)
                )
                for (item in group.items) {
                    when (item) {
                        ReaderEditItem.OrganizePages -> EditRow(
                            Icons.Default.GridView, group.category, stringResource(R.string.edit_organize_pages),
                            stringResource(R.string.edit_organize_pages_sub), onOrganizePages
                        )
                        is ReaderEditItem.Tool -> EditRow(
                            item.tool.icon, group.category, stringResource(item.tool.nameRes), stringResource(item.tool.descRes)
                        ) { onTool(item.tool) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditRow(icon: ImageVector, category: ToolCategory, title: String, subtitle: String, onClick: () -> Unit) {
    val s = MaterialTheme.colorScheme
    val (bg, fg) = when (category) {
        ToolCategory.ORGANIZE -> s.primaryContainer to s.onPrimaryContainer
        ToolCategory.CONVERT -> s.tertiaryContainer to s.onTertiaryContainer
        ToolCategory.EDIT -> s.secondaryContainer to s.onSecondaryContainer
        ToolCategory.SECURITY -> s.surfaceVariant to s.onSurfaceVariant
    }
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(shape = RoundedCornerShape(14.dp), color = bg, modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = fg, modifier = Modifier.size(24.dp)) }
        }
        Spacer(Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = s.onSurfaceVariant)
        }
    }
}
