package com.pdfcraft.mobile.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.util.OutputEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

object MergeRunner : ToolRunner {
    override val toolId = "merge"
    override val input = ToolInput.MULTIPLE_PDFS
    override val runLabel = "Unir"
    override fun createSession(): ToolSession = MergeSession()
}

private data class MergeEntry(
    val file: PickedFile,
    val local: File? = null,
    val pages: Int? = null,
    val password: String? = null,
    val needsPassword: Boolean = false,
    val wrongPassword: Boolean = false,
    val error: String? = null
)

private class MergeSession : ToolSession {
    private var sourceInputs: List<PickedFile>? = null
    private var entries by mutableStateOf(listOf<MergeEntry>())

    override val showsInputList: Boolean get() = false

    private fun update(uri: android.net.Uri, f: (MergeEntry) -> MergeEntry) {
        entries = entries.map { if (it.file.uri == uri) f(it) else it }
    }

    private fun move(index: Int, delta: Int) {
        val j = index + delta
        if (index !in entries.indices || j !in entries.indices) return
        entries = entries.toMutableList().also { val e = it.removeAt(index); it.add(j, e) }
    }

    @Composable
    override fun Options(inputs: List<PickedFile>) {
        val context = LocalContext.current
        if (sourceInputs != inputs) {
            sourceInputs = inputs
            entries = inputs.map { MergeEntry(it) }
        }
        // (Re)load page counts for entries that are not resolved yet or got a new password.
        LaunchedEffect(entries.map { Triple(it.file.uri, it.password, it.local == null) }) {
            for (e in entries) {
                if (e.pages != null || e.error != null || (e.needsPassword && e.password == null)) continue
                val result = withContext(Dispatchers.IO) {
                    val local = try {
                        e.local ?: ToolRunContext(context) {}.copyToCache(e.file)
                    } catch (ex: Exception) {
                        return@withContext e.copy(error = ex.message ?: "No se pudo leer el archivo")
                    }
                    when (val r = tryOpenPdf(local.absolutePath, e.password)) {
                        is OpenResult.Ok -> {
                            val n = PdfCraftBridge.pageCount(r.handle)
                            PdfCraftBridge.close(r.handle)
                            e.copy(local = local, pages = n, needsPassword = false, wrongPassword = false)
                        }
                        is OpenResult.NeedsPassword -> e.copy(local = local, needsPassword = true, wrongPassword = r.wrongPassword, password = null)
                        is OpenResult.Failed -> e.copy(local = local, error = r.message)
                    }
                }
                update(e.file.uri) { result }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Orden de unión (${entries.size} PDF)",
                style = MaterialTheme.typography.titleSmall
            )
            entries.forEachIndexed { i, e ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${i + 1}. ${e.file.name}", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    when {
                                        e.error != null -> e.error
                                        e.needsPassword -> "Protegido con contraseña"
                                        e.pages != null -> "${e.pages} ${if (e.pages == 1) "página" else "páginas"}"
                                        else -> "Leyendo…"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (e.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { move(i, -1) }, enabled = i > 0) { Icon(Icons.Default.ArrowUpward, "Subir") }
                            IconButton(onClick = { move(i, 1) }, enabled = i < entries.size - 1) { Icon(Icons.Default.ArrowDownward, "Bajar") }
                            IconButton(onClick = { entries = entries.filterIndexed { k, _ -> k != i } }) { Icon(Icons.Default.Close, "Quitar") }
                        }
                        if (e.needsPassword) {
                            PasswordPrompt("Contraseña de ${e.file.name}", e.wrongPassword) { pwd ->
                                update(e.file.uri) { it.copy(password = pwd) }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun validate(inputs: List<PickedFile>): String? = when {
        entries.size < 2 -> "Selecciona al menos 2 PDF para unir"
        entries.any { it.error != null || it.needsPassword || it.pages == null } -> "Revisa los PDF marcados: no se pueden leer o falta su contraseña"
        else -> null
    }

    override suspend fun run(ctx: ToolRunContext, inputs: List<PickedFile>): List<OutputEntry> {
        val list = entries
        val paths = list.map { (it.local?.takeIf(File::exists) ?: ctx.copyToCache(it.file)).absolutePath }
        val tmp = ctx.newTempFile("pdf")
        try {
            PdfCraftBridge.merge(paths, list.map { it.password }, tmp.absolutePath)
            return listOf(ctx.saveOutput(tmp, list.first().file.name, "unido"))
        } finally {
            tmp.delete()
        }
    }
}
