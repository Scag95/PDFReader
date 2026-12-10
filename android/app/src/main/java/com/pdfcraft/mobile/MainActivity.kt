package com.pdfcraft.mobile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.lifecycleScope
import com.pdfcraft.mobile.model.AppScreen
import com.pdfcraft.mobile.model.OpenPdfDocument
import com.pdfcraft.mobile.model.PageOrganizeItem
import com.pdfcraft.mobile.model.RecentPdfEntry
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.ui.AppShell
import com.pdfcraft.mobile.ui.AppTab
import com.pdfcraft.mobile.ui.tools.ToolDef
import com.pdfcraft.mobile.ui.tools.ToolFlowScreen
import com.pdfcraft.mobile.ui.tools.ToolRegistry
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.UriActions
import com.pdfcraft.mobile.ui.OrganizePagesScreen
import com.pdfcraft.mobile.ui.PdfViewerScreen
import com.pdfcraft.mobile.ui.theme.PdfCraftTheme
import com.pdfcraft.mobile.util.PdfFileHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {

    private var screen by mutableStateOf(AppScreen.HOME)
    private var openDoc by mutableStateOf<OpenPdfDocument?>(null)
    private var recents by mutableStateOf<List<RecentPdfEntry>>(emptyList())
    private var isBusy by mutableStateOf(false)
    private var tab by mutableStateOf(AppTab.HOME)
    private var activeTool by mutableStateOf<ToolDef?>(null)

    private var pendingPasswordFile by mutableStateOf<Pair<File, String>?>(null)
    private var exportedFilePrompt by mutableStateOf<Pair<File, String>?>(null)
    private var pendingSaveAsFile: File? = null

    private val pickPdfLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) openPdfFromUri(uri)
    }

    private val saveAsLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri: Uri? ->
        val src = pendingSaveAsFile
        pendingSaveAsFile = null
        if (destUri != null && src != null) {
            lifecycleScope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        PdfFileHelper.copyFileToUri(this@MainActivity, src, destUri)
                    }
                    Toast.makeText(this@MainActivity, "PDF guardado correctamente", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, "Error al guardar: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        recents = PdfFileHelper.loadRecents(this)
        handleIncomingIntent(intent)

        setContent {
            PdfCraftTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    val doc = openDoc
                    // System Back: Organize -> viewer, viewer -> the tab it was opened from (`tab` is kept).
                    BackHandler(enabled = screen != AppScreen.HOME) {
                        if (screen == AppScreen.ORGANIZE) {
                            screen = AppScreen.VIEWER
                        } else {
                            closeCurrentDocument()
                            screen = AppScreen.HOME
                        }
                    }
                    when (screen) {
                        AppScreen.HOME -> {
                            val tool = activeTool
                            val runner = tool?.let { ToolRegistry.runnerFor(it) }
                            if (tool != null && runner != null) {
                                ToolFlowScreen(
                                    tool = tool,
                                    runner = runner,
                                    onBack = { activeTool = null },
                                    onOpenOutput = { openOutput(it) }
                                )
                            } else {
                                AppShell(
                                    tab = tab,
                                    onTabChange = { tab = it },
                                    recents = recents,
                                    onPickPdf = { pickPdfLauncher.launch(arrayOf("application/pdf")) },
                                    onOpenRecent = { entry -> openLocalPdf(File(entry.filePath), entry.displayName) },
                                    onOpenOutput = { openOutput(it) },
                                    onToolClick = { t ->
                                        if (ToolRegistry.runnerFor(t) != null) {
                                            activeTool = t
                                            true
                                        } else false
                                    },
                                    onRecentsChanged = { recents = PdfFileHelper.loadRecents(this@MainActivity) }
                                )
                            }
                        }

                        AppScreen.VIEWER -> if (doc != null) {
                            PdfViewerScreen(
                                document = doc,
                                onBack = {
                                    closeCurrentDocument()
                                    screen = AppScreen.HOME
                                },
                                onSaveCopy = {
                                    pendingSaveAsFile = doc.file
                                    saveAsLauncher.launch(doc.displayName)
                                },
                                onShare = { PdfFileHelper.sharePdf(this@MainActivity, doc.file) },
                                onOpenOrganize = { screen = AppScreen.ORGANIZE }
                            )
                        } else {
                            screen = AppScreen.HOME
                        }

                        AppScreen.ORGANIZE -> if (doc != null) {
                            OrganizePagesScreen(
                                document = doc,
                                onBack = { screen = AppScreen.VIEWER },
                                onSaveReorganized = { items ->
                                    exportPages(doc, items, suffix = "organizado", openAfter = true)
                                },
                                onExtractSelected = { selected ->
                                    exportPages(doc, selected, suffix = "extraido", openAfter = false)
                                }
                            )
                        } else {
                            screen = AppScreen.HOME
                        }
                    }

                    if (isBusy) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }

                    pendingPasswordFile?.let { (file, name) ->
                        PasswordPromptDialog(
                            fileName = name,
                            onDismiss = { pendingPasswordFile = null },
                            onSubmit = { pwd ->
                                pendingPasswordFile = null
                                openLocalPdf(file, name, password = pwd)
                            }
                        )
                    }

                    exportedFilePrompt?.let { (file, label) ->
                        AlertDialog(
                            onDismissRequest = { exportedFilePrompt = null },
                            title = { Text(label) },
                            text = { Text("¿Qué quieres hacer con el nuevo PDF?") },
                            confirmButton = {
                                TextButton(onClick = {
                                    exportedFilePrompt = null
                                    pendingSaveAsFile = file
                                    saveAsLauncher.launch(file.name)
                                }) {
                                    Text("Guardar en dispositivo")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    exportedFilePrompt = null
                                    PdfFileHelper.sharePdf(this@MainActivity, file, label)
                                }) {
                                    Text("Compartir")
                                }
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onDestroy() {
        super.onDestroy()
        closeCurrentDocument()
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { openPdfFromUri(it) }
        }
    }

    private fun openOutput(entry: OutputEntry) {
        if (entry.isPdf) openPdfFromUri(entry.uri)
        else UriActions.openWith(this, entry.uri, entry.mimeType)
    }

    private fun openPdfFromUri(uri: Uri) {
        lifecycleScope.launch {
            isBusy = true
            try {
                val (file, name) = withContext(Dispatchers.IO) {
                    val displayName = PdfFileHelper.getFileName(this@MainActivity, uri)
                    val localFile = PdfFileHelper.copyUriToLocalFile(this@MainActivity, uri, displayName)
                    localFile to displayName
                }
                openLocalPdf(file, name)
            } catch (e: Exception) {
                isBusy = false
                Toast.makeText(this@MainActivity, "Error abriendo archivo: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openLocalPdf(file: File, displayName: String, password: String? = null) {
        lifecycleScope.launch {
            isBusy = true
            try {
                val (newDoc, thumbPath) = withContext(Dispatchers.IO) {
                    val handle = PdfCraftBridge.open(file.absolutePath, password)
                    if (handle == 0L) error("No se pudo abrir el PDF")
                    val sizes = PdfCraftBridge.pageSizes(handle)
                    val firstSize = sizes.firstOrNull()
                    val thumb = if (firstSize != null) {
                        val scale = (180f / firstSize.widthPt.coerceAtLeast(1f)).coerceIn(0.15f, 0.8f)
                        PdfCraftBridge.renderPage(handle, 0, scale, preview = true)
                            ?.let { bmp -> PdfFileHelper.saveCoverThumbnail(this@MainActivity, file, bmp) }
                    } else null
                    OpenPdfDocument(handle, file, displayName, sizes) to thumb
                }
                closeCurrentDocument()
                openDoc = newDoc
                PdfFileHelper.saveRecent(this@MainActivity, file, displayName, newDoc.pageCount, thumbPath)
                recents = PdfFileHelper.loadRecents(this@MainActivity)
                screen = AppScreen.VIEWER
            } catch (e: Exception) {
                val msg = e.message ?: "Error desconocido"
                if (msg.contains("password", ignoreCase = true)) {
                    pendingPasswordFile = file to displayName
                } else {
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_LONG).show()
                }
            } finally {
                isBusy = false
            }
        }
    }

    private fun exportPages(
        doc: OpenPdfDocument,
        items: List<PageOrganizeItem>,
        suffix: String,
        openAfter: Boolean
    ) {
        lifecycleScope.launch {
            isBusy = true
            try {
                val outFile = withContext(Dispatchers.IO) {
                    val target = PdfFileHelper.createTempOutputFile(this@MainActivity, doc.displayName, suffix)
                    val indices = items.map { it.originalIndex }.toIntArray()
                    val rotations = items.map { it.extraRotationDeg }.toIntArray()
                    val ok = PdfCraftBridge.saveReorganized(doc.handle, indices, rotations, target.absolutePath)
                    if (!ok || !target.exists()) error("No se pudo generar el PDF")
                    target
                }
                if (openAfter) {
                    openLocalPdf(outFile, outFile.name)
                }
                val title = if (openAfter) "PDF reorganizado listo" else "Páginas extraídas (${items.size})"
                exportedFilePrompt = outFile to title
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "Error: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                isBusy = false
            }
        }
    }

    private fun closeCurrentDocument() {
        openDoc?.let { PdfCraftBridge.close(it.handle) }
        openDoc = null
    }
}

@Composable
private fun PasswordPromptDialog(
    fileName: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var pwd by mutableStateOf("")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PDF protegido") },
        text = {
            OutlinedTextField(
                value = pwd,
                onValueChange = { pwd = it },
                label = { Text("Contraseña para $fileName") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation()
            )
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(pwd) }) { Text("Abrir") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
