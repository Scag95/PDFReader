package com.pdfcraft.mobile.ui.tools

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

/** Tool categories, in the delivery order ("Por tandas"). */
enum class ToolCategory(val label: String) {
    ORGANIZE("Organizar"),
    CONVERT("Convertir"),
    EDIT("Editar"),
    SECURITY("Seguridad")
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
    val name: String,
    val description: String,
    val icon: ImageVector,
    val category: ToolCategory,
    val implemented: Boolean = false
)

/** The 22 tools (odd/tasks/pdfcraft-libre.md S5). */
object ToolCatalog {
    val all: List<ToolDef> = listOf(
        // Organizar
        ToolDef("merge", "Unir PDF", "Combina varios PDF en uno solo", Icons.Filled.MergeType, ToolCategory.ORGANIZE, implemented = true),
        ToolDef("split", "Dividir PDF", "Separa un PDF por rangos o cada N páginas", Icons.Filled.CallSplit, ToolCategory.ORGANIZE, implemented = true),
        ToolDef("rotate", "Rotar páginas", "Gira todas las páginas o solo las elegidas", Icons.Filled.RotateRight, ToolCategory.ORGANIZE, implemented = true),
        ToolDef("delete_pages", "Eliminar páginas", "Quita las páginas que no necesitas", Icons.Filled.Delete, ToolCategory.ORGANIZE, implemented = true),
        ToolDef("reorder_pages", "Reordenar páginas", "Cambia el orden de las páginas", Icons.Filled.SwapVert, ToolCategory.ORGANIZE, implemented = true),
        ToolDef("extract_pages", "Extraer páginas", "Crea un PDF nuevo con las páginas elegidas", Icons.Filled.ContentCut, ToolCategory.ORGANIZE, implemented = true),
        // Convertir
        ToolDef("image_to_pdf", "Imagen a PDF", "Convierte fotos e imágenes en un PDF", Icons.Filled.Image, ToolCategory.CONVERT, implemented = true),
        ToolDef("pdf_to_image", "PDF a imagen", "Exporta las páginas como JPG o PNG", Icons.Filled.PhotoLibrary, ToolCategory.CONVERT, implemented = true),
        ToolDef("extract_images", "Extraer imágenes", "Saca las imágenes incrustadas en el PDF", Icons.Filled.Collections, ToolCategory.CONVERT, implemented = true),
        ToolDef("grayscale", "Escala de grises", "Convierte el documento a blanco y negro", Icons.Filled.FilterBAndW, ToolCategory.CONVERT, implemented = true),
        ToolDef("compress", "Comprimir PDF", "Reduce el tamaño del archivo", Icons.Filled.Compress, ToolCategory.CONVERT, implemented = true),
        // Editar
        ToolDef("watermark", "Marca de agua", "Añade un texto o sello a cada página", Icons.Filled.WaterDrop, ToolCategory.EDIT, implemented = true),
        ToolDef("page_numbers", "Numerar páginas", "Añade el número de página", Icons.Filled.Numbers, ToolCategory.EDIT, implemented = true),
        ToolDef("sign", "Firmar", "Dibuja tu firma y colócala en la página", Icons.Filled.Draw, ToolCategory.EDIT, implemented = true),
        ToolDef("annotate", "Anotar", "Dibuja, escribe y añade notas en el PDF", Icons.Filled.EditNote, ToolCategory.EDIT, implemented = true),
        ToolDef("crop", "Recortar", "Ajusta los márgenes de las páginas", Icons.Filled.Crop, ToolCategory.EDIT, implemented = true),
        ToolDef("resize", "Cambiar tamaño", "Convierte las páginas a otro formato", Icons.Filled.AspectRatio, ToolCategory.EDIT, implemented = true),
        ToolDef("flatten", "Aplanar", "Fija anotaciones y formularios en la página", Icons.Filled.Layers, ToolCategory.EDIT, implemented = true),
        // Seguridad
        ToolDef("protect", "Proteger", "Añade una contraseña al PDF", Icons.Filled.Lock, ToolCategory.SECURITY, implemented = true),
        ToolDef("unlock", "Desbloquear", "Quita la contraseña de un PDF", Icons.Filled.LockOpen, ToolCategory.SECURITY, implemented = true),
        ToolDef("redact", "Censurar", "Borra de verdad texto e imágenes sensibles", Icons.Filled.VisibilityOff, ToolCategory.SECURITY, implemented = true),
        ToolDef("metadata", "Metadatos", "Consulta y edita título, autor y más", Icons.Filled.Info, ToolCategory.SECURITY, implemented = true)
    )

    fun byId(id: String): ToolDef? = all.firstOrNull { it.id == id }
    fun byCategory(category: ToolCategory): List<ToolDef> = all.filter { it.category == category }

    /** Case-insensitive match on name or description; [category] null means all. */
    fun search(query: String, category: ToolCategory? = null): List<ToolDef> {
        val q = query.trim()
        return all.filter { tool ->
            (category == null || tool.category == category) &&
                (q.isEmpty() || tool.name.contains(q, ignoreCase = true) ||
                    tool.description.contains(q, ignoreCase = true))
        }
    }
}
