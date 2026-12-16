package com.pdfcraft.mobile.ui.tools

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FilterBAndW
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.Numbers
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.ui.graphics.vector.ImageVector
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.Strings

/** Tool categories, in the delivery order ("Por tandas"). */
enum class ToolCategory(@StringRes val labelRes: Int) {
    ORGANIZE(R.string.cat_organize),
    CONVERT(R.string.cat_convert),
    EDIT(R.string.cat_edit),
    SECURITY(R.string.cat_security)
}

/**
 * Static description of one tool.
 *
 * @property id stable identifier; also the key used in [ToolRegistry].
 * @property implemented true once the tool logic exists. A tool is only launchable when
 *   `implemented` is true AND a [ToolRunner] is registered for [id]. Flip it in the catalog below
 *   when adding a tool.
 */
data class ToolDef(
    val id: String,
    @StringRes val nameRes: Int,
    @StringRes val descRes: Int,
    val icon: ImageVector,
    val category: ToolCategory,
    val implemented: Boolean = false
)

/** The 23 tools (odd/tasks/pdfcraft-libre.md S5, plus «Editar texto» from odd/tasks/edit-text.md S4). */
object ToolCatalog {
    val all: List<ToolDef> = listOf(
        // Organizar
        ToolDef("merge", R.string.tool_merge_name, R.string.tool_merge_desc, Icons.Filled.MergeType, ToolCategory.ORGANIZE, implemented = true),
        ToolDef("split", R.string.tool_split_name, R.string.tool_split_desc, Icons.Filled.CallSplit, ToolCategory.ORGANIZE, implemented = true),
        ToolDef("rotate", R.string.tool_rotate_name, R.string.tool_rotate_desc, Icons.Filled.RotateRight, ToolCategory.ORGANIZE, implemented = true),
        ToolDef("delete_pages", R.string.tool_delete_pages_name, R.string.tool_delete_pages_desc, Icons.Filled.Delete, ToolCategory.ORGANIZE, implemented = true),
        ToolDef("reorder_pages", R.string.tool_reorder_pages_name, R.string.tool_reorder_pages_desc, Icons.Filled.SwapVert, ToolCategory.ORGANIZE, implemented = true),
        ToolDef("extract_pages", R.string.tool_extract_pages_name, R.string.tool_extract_pages_desc, Icons.Filled.ContentCut, ToolCategory.ORGANIZE, implemented = true),
        // Convertir
        ToolDef("image_to_pdf", R.string.tool_image_to_pdf_name, R.string.tool_image_to_pdf_desc, Icons.Filled.Image, ToolCategory.CONVERT, implemented = true),
        ToolDef("pdf_to_image", R.string.tool_pdf_to_image_name, R.string.tool_pdf_to_image_desc, Icons.Filled.PhotoLibrary, ToolCategory.CONVERT, implemented = true),
        ToolDef("extract_images", R.string.tool_extract_images_name, R.string.tool_extract_images_desc, Icons.Filled.Collections, ToolCategory.CONVERT, implemented = true),
        ToolDef("grayscale", R.string.tool_grayscale_name, R.string.tool_grayscale_desc, Icons.Filled.FilterBAndW, ToolCategory.CONVERT, implemented = true),
        ToolDef("compress", R.string.tool_compress_name, R.string.tool_compress_desc, Icons.Filled.Compress, ToolCategory.CONVERT, implemented = true),
        // Editar
        ToolDef("edit_text", R.string.tool_edit_text_name, R.string.tool_edit_text_desc, Icons.Filled.TextFields, ToolCategory.EDIT, implemented = true),
        ToolDef("watermark", R.string.tool_watermark_name, R.string.tool_watermark_desc, Icons.Filled.WaterDrop, ToolCategory.EDIT, implemented = true),
        ToolDef("page_numbers", R.string.tool_page_numbers_name, R.string.tool_page_numbers_desc, Icons.Filled.Numbers, ToolCategory.EDIT, implemented = true),
        ToolDef("sign", R.string.tool_sign_name, R.string.tool_sign_desc, Icons.Filled.Draw, ToolCategory.EDIT, implemented = true),
        ToolDef("annotate", R.string.tool_annotate_name, R.string.tool_annotate_desc, Icons.Filled.EditNote, ToolCategory.EDIT, implemented = true),
        ToolDef("crop", R.string.tool_crop_name, R.string.tool_crop_desc, Icons.Filled.Crop, ToolCategory.EDIT, implemented = true),
        ToolDef("resize", R.string.tool_resize_name, R.string.tool_resize_desc, Icons.Filled.AspectRatio, ToolCategory.EDIT, implemented = true),
        ToolDef("flatten", R.string.tool_flatten_name, R.string.tool_flatten_desc, Icons.Filled.Layers, ToolCategory.EDIT, implemented = true),
        // Seguridad
        ToolDef("protect", R.string.tool_protect_name, R.string.tool_protect_desc, Icons.Filled.Lock, ToolCategory.SECURITY, implemented = true),
        ToolDef("unlock", R.string.tool_unlock_name, R.string.tool_unlock_desc, Icons.Filled.LockOpen, ToolCategory.SECURITY, implemented = true),
        ToolDef("redact", R.string.tool_redact_name, R.string.tool_redact_desc, Icons.Filled.VisibilityOff, ToolCategory.SECURITY, implemented = true),
        ToolDef("metadata", R.string.tool_metadata_name, R.string.tool_metadata_desc, Icons.Filled.Info, ToolCategory.SECURITY, implemented = true)
    )

    fun byId(id: String): ToolDef? = all.firstOrNull { it.id == id }
    fun byCategory(category: ToolCategory): List<ToolDef> = all.filter { it.category == category }

    /** Case-insensitive match on name or description; [category] null means all. */
    fun search(query: String, category: ToolCategory? = null, strings: Strings = AppText): List<ToolDef> {
        val q = query.trim()
        return all.filter { tool ->
            (category == null || tool.category == category) &&
                (q.isEmpty() || strings.get(tool.nameRes).contains(q, ignoreCase = true) ||
                    strings.get(tool.descRes).contains(q, ignoreCase = true))
        }
    }
}
