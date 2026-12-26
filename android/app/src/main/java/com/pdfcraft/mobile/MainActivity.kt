package com.pdfcraft.mobile

import android.content.Context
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
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.lifecycleScope
import com.pdfcraft.mobile.model.AppScreen
import com.pdfcraft.mobile.model.OpenPdfDocument
import com.pdfcraft.mobile.model.PageOrganizeItem
import com.pdfcraft.mobile.model.RecentPdfEntry
import com.pdfcraft.mobile.nativebridge.PdfCraftBridge
import com.pdfcraft.mobile.reader.ReaderViewModel
import com.pdfcraft.mobile.settings.AppLanguage
import com.pdfcraft.mobile.settings.LanguageStore
import com.pdfcraft.mobile.settings.AppPalette
import com.pdfcraft.mobile.settings.PaletteStore
import com.pdfcraft.mobile.settings.ThemeMode
import com.pdfcraft.mobile.settings.ThemeStore
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.activity.SystemBarStyle
import android.graphics.Color
import com.pdfcraft.mobile.ui.AppShell
import com.pdfcraft.mobile.ui.AppTab
import com.pdfcraft.mobile.ui.tabAfterBack
import androidx.activity.viewModels
import com.pdfcraft.mobile.ui.tools.PickedFile
import com.pdfcraft.mobile.ui.tools.ToolDef
import com.pdfcraft.mobile.ui.tools.ToolFlowScreen
import com.pdfcraft.mobile.ui.tools.ToolRegistry
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.userError
import com.pdfcraft.mobile.util.UriActions
import com.pdfcraft.mobile.ui.OrganizePagesScreen
import com.pdfcraft.mobile.ui.PdfViewerScreen
import com.pdfcraft.mobile.ui.theme.PdfCraftTheme
import com.pdfcraft.mobile.util.PdfFileHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val LIGHT_SCRIM = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DARK_SCRIM = Color.argb(0x80, 0x1b, 0x1b, 0x1b)

class MainActivity : ComponentActivity() {

    // Screen + open document live in the ViewModel so they survive Activity recreation (theme change).
    private val reader: ReaderViewModel by viewModels()
    private var screen: AppScreen
        get() = reader.screen
        set(v) { reader.screen = v }
    private val openDoc: OpenPdfDocument? get() = reader.openDoc
    private var recents by mutableStateOf<List<RecentPdfEntry>>(emptyList())
    private var isBusy by mutableStateOf(false)
    private var themeMode by mutableStateOf(ThemeMode.SYSTEM)
    private var palette by mutableStateOf(AppPalette.DEFAULT)
    private var language by mutableStateOf(AppLanguage.SYSTEM)
    private val shell: com.pdfcraft.mobile.ui.ShellViewModel by viewModels()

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
                    Toast.makeText(this@MainActivity, AppText.get(R.string.pdf_saved_ok), Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this@MainActivity, AppText.get(R.string.error_saving, com.pdfcraft.mobile.util.friendlyError(e)), Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    /** API 26-32: apply the stored app language to this Activity's resources (API 33+ does it in the system). */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageStore.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppText.attach(this)
        enableEdgeToEdge()
        recents = PdfFileHelper.loadRecents(this)
        themeMode = ThemeStore.load(this)
        language = LanguageStore.load(this)
        palette = PaletteStore.load(this)
        // Only on a fresh start: a recreation must not reopen the VIEW intent's document.
        if (savedInstanceState == null) handleIncomingIntent(intent)

        setContent {
            val darkTheme = themeMode.isDark(isSystemInDarkTheme())
            // System bar icons follow the app theme, not the system one (Oscuro forced on a light system).
            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { darkTheme }
                )
                onDispose {}
            }
            PdfCraftTheme(darkTheme = darkTheme, palette = palette) {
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
                    // System Back from Herramientas/Archivos/Ajustes returns to Inicio; on Inicio it exits.
                    BackHandler(enabled = screen == AppScreen.HOME && shell.flow == null && tabAfterBack(shell.tab) != null) {
                        tabAfterBack(shell.tab)?.let { shell.tab = it }
                    }
                    when (screen) {
                        AppScreen.HOME -> {
                            val flow = shell.flow
                            if (flow != null) {
                                ToolFlowScreen(
                                    state = flow,
                                    onBack = { shell.closeTool() },
                                    onOpenOutput = { openOutput(it) }
                                )
                            } else {
                                AppShell(
                                    tab = shell.tab,
                                    onTabChange = { shell.tab = it },
                                    recents = recents,
                                    onPickPdf = { pickPdfLauncher.launch(arrayOf("application/pdf")) },
                                    onOpenRecent = { entry -> openLocalPdf(File(entry.filePath), entry.displayName) },
                                    onOpenOutput = { openOutput(it) },
                                    onToolClick = { t ->
                                        if (ToolRegistry.runnerFor(t) != null) {
                                            ToolRegistry.runnerFor(t)?.let { r -> shell.openTool(t, r) }
                                            true
                                        } else false
                                    },
                                    onRecentsChanged = { recents = PdfFileHelper.loadRecents(this@MainActivity) },
                                    themeMode = themeMode,
                                    onThemeModeChange = { themeMode = it; ThemeStore.save(this@MainActivity, it) },
                                    language = language,
                                    onLanguageChange = { language = it; LanguageStore.set(this@MainActivity, it) },
                                    palette = palette,
                                    onPaletteChange = { palette = it; PaletteStore.save(this@MainActivity, it) }
                                )
                            }
                        }

                        AppScreen.VIEWER -> if (doc != null && shell.flow != null && shell.fromReader) {
                            // Tool opened from the reader's «Editar» sheet: the document stays open
                            // (handle + page live in ReaderViewModel); Back returns to it.
                            ToolFlowScreen(
                                state = shell.flow!!,
                                onBack = { shell.closeTool() },
                                onOpenOutput = { openOutput(it) },
                                backFromOptionsCloses = true
                            )
                        } else if (doc != null) {
                            key(doc.handle) {
                            PdfViewerScreen(
                                document = doc,
                                reader = reader,
                                onBack = {
                                    closeCurrentDocument()
                                    screen = AppScreen.HOME
                                },
                                onSaveCopy = {
                                    pendingSaveAsFile = doc.file
                                    saveAsLauncher.launch(doc.displayName)
                                },
                                onShare = { PdfFileHelper.sharePdf(this@MainActivity, doc.file, doc.displayName) },
                                onOpenWith = { PdfFileHelper.openPdfWith(this@MainActivity, doc.file, doc.displayName) },
                                onOpenOrganize = { screen = AppScreen.ORGANIZE },
                                onOpenTool = { t ->
                                    ToolRegistry.runnerFor(t)?.let { r ->
                                        // The viewer's cache copy is a plain file: tools read it like a picked URI.
                                        val preload = PickedFile(Uri.fromFile(doc.file), doc.displayName, doc.file.length())
                                        shell.openTool(t, r, listOf(preload))
                                    }
                                }
                            )
                            }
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
                            text = { Text(stringResource(R.string.export_prompt)) },
                            confirmButton = {
                                TextButton(onClick = {
                                    exportedFilePrompt = null
                                    pendingSaveAsFile = file
                                    saveAsLauncher.launch(file.name)
                                }) {
                                    Text(stringResource(R.string.export_save_device))
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    exportedFilePrompt = null
                                    PdfFileHelper.sharePdf(this@MainActivity, file, file.name, label)
                                }) {
                                    Text(stringResource(R.string.action_share))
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

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { openPdfFromUri(it) }
        }
    }

    private fun openOutput(entry: OutputEntry) {
        // Opening a result from a tool launched in the reader replaces the document: leave that flow.
        if (shell.fromReader && entry.isPdf) shell.closeTool()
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
                Toast.makeText(this@MainActivity, AppText.get(R.string.error_opening_file, com.pdfcraft.mobile.util.friendlyError(e)), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun openLocalPdf(file: File, displayName: String, password: String? = null) {
        lifecycleScope.launch {
            isBusy = true
            try {
                val (newDoc, thumbPath) = withContext(Dispatchers.IO) {
                    val handle = PdfCraftBridge.open(file.absolutePath, password)
                    if (handle == 0L) userError(AppText.get(R.string.err_open_simple))
                    val sizes = PdfCraftBridge.pageSizes(handle)
                    val firstSize = sizes.firstOrNull()
                    val thumb = if (firstSize != null) {
                        val scale = (180f / firstSize.widthPt.coerceAtLeast(1f)).coerceIn(0.15f, 0.8f)
                        PdfCraftBridge.renderPage(handle, 0, scale, preview = true)
                            ?.let { bmp -> PdfFileHelper.saveCoverThumbnail(this@MainActivity, file, bmp) }
                    } else null
                    OpenPdfDocument(handle, file, displayName, sizes) to thumb
                }
                reader.setDocument(newDoc)
                PdfFileHelper.saveRecent(this@MainActivity, file, displayName, newDoc.pageCount, thumbPath)
                recents = PdfFileHelper.loadRecents(this@MainActivity)
                screen = AppScreen.VIEWER
            } catch (e: Exception) {
                val raw = e.message.orEmpty()
                val msg = com.pdfcraft.mobile.util.friendlyError(e)
                if (raw.contains("password", ignoreCase = true) || raw.contains("encrypt", ignoreCase = true)) {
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
                    if (!ok || !target.exists()) userError(AppText.get(R.string.err_generate_pdf))
                    target
                }
                if (openAfter) {
                    openLocalPdf(outFile, outFile.name)
                }
                val title = if (openAfter) AppText.get(R.string.export_ready_reorganized) else AppText.get(R.string.export_extracted, items.size)
                exportedFilePrompt = outFile to title
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, AppText.get(R.string.error_prefixed, com.pdfcraft.mobile.util.friendlyError(e)), Toast.LENGTH_LONG).show()
            } finally {
                isBusy = false
            }
        }
    }

    private fun closeCurrentDocument() {
        reader.closeDocument()
    }
}

@Composable
private fun PasswordPromptDialog(
    fileName: String,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit
) {
    var pwd by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.pdf_protected)) },
        text = {
            OutlinedTextField(
                value = pwd,
                onValueChange = { pwd = it },
                label = { Text(stringResource(R.string.password_for, fileName)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation()
            )
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(pwd) }) { Text(stringResource(R.string.action_open)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}
