package com.pdfcraft.mobile.ui.tools

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pdfcraft.mobile.R
import com.pdfcraft.mobile.util.AppText
import com.pdfcraft.mobile.util.OutputEntry
import com.pdfcraft.mobile.util.OutputStore
import com.pdfcraft.mobile.util.PdfFileHelper
import com.pdfcraft.mobile.util.UriActions
import com.pdfcraft.mobile.util.friendlyError
import com.pdfcraft.mobile.util.userError
import com.pdfcraft.mobile.util.reportError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/*
 * Shared tool flow: pick input -> options -> run (progress / error) -> result (open / share / save copy).
 *
 * HOW TO ADD A TOOL (T3+):
 *  1. Implement [ToolRunner] (one object) and [ToolSession] (the per-run state: option values + run()).
 *  2. Register it once: `ToolRegistry.register(MergeRunner)` (see the init block of
 *     ToolRegistry below — add the line there).
 *  3. Set `implemented = true` for the tool's entry in [ToolCatalog].
 * The shell then launches [ToolFlowScreen] when the user taps the tool. Nothing else to wire.
 */

/** What the first step asks the user to pick. */
enum class ToolInput(val mimeTypes: Array<String>, val multiple: Boolean, @StringRes val promptRes: Int, @StringRes val pickLabelRes: Int) {
    SINGLE_PDF(arrayOf("application/pdf"), false, R.string.tool_prompt_single, R.string.tool_pick_pdf),
    MULTIPLE_PDFS(arrayOf("application/pdf"), true, R.string.tool_prompt_multi, R.string.tool_pick_pdf),
    IMAGES(arrayOf("image/*"), true, R.string.tool_prompt_images, R.string.tool_pick_images)
}

/** A file chosen by the user (content URI + metadata). */
data class PickedFile(val uri: Uri, val name: String, val sizeBytes: Long)

/**
 * Entry point of a tool. Stateless singleton: all per-run state lives in the [ToolSession]
 * created by [createSession] each time the flow starts.
 */
interface ToolRunner {
    /** Must equal the [ToolDef.id] in [ToolCatalog]. */
    val toolId: String

    /** Which kind of input step to show. */
    val input: ToolInput

    /** Label of the primary button on the options step. */
    @get:StringRes val runLabelRes: Int get() = R.string.tool_run_default

    fun createSession(): ToolSession
}

/** State and logic for one run of a tool. */
interface ToolSession {
    /** Options content slot, shown above the primary button. Hold option state in fields of the session. */
    @Composable
    fun Options(inputs: List<PickedFile>) {}

    /** Set false when [Options] already lists the picked files itself (e.g. Merge). */
    val showsInputList: Boolean get() = true

    /**
     * Opt-in: true to replace the whole options step (scaffold top bar, file row, «Change selection», error
     * text and run button) with [FullScreenOptions]. Default false: the scaffold draws the step as always.
     */
    val fullScreenOptions: Boolean get() = false

    /** The options step drawn by the session itself when [fullScreenOptions]; run and leave through [scope]. */
    @Composable
    fun FullScreenOptions(scope: FullScreenToolScope) {}

    /** Optional summary shown on the result step (sizes saved, skipped items…). Read after [run]. */
    val resultNote: String? get() = null

    /** Return a user-facing error message to block running (shown under the options), or null if OK. */
    fun validate(inputs: List<PickedFile>): String? = null

    /**
     * Runs on [Dispatchers.IO]. Throw an exception with a user-readable message to report an error.
     * Write results with [ToolRunContext.saveOutput] and return the entries (shown in the result step).
     */
    suspend fun run(ctx: ToolRunContext, inputs: List<PickedFile>): List<OutputEntry>

    /** Inputs as the user currently sees them (e.g. after removing items in [Options]); "+" appends to these. */
    fun currentInputs(inputs: List<PickedFile>): List<PickedFile> = inputs

    /** Called when the flow is discarded for good (not on configuration changes): delete cache copies. */
    fun release() {}
}

/** What the scaffold hands a [ToolSession.fullScreenOptions] session that draws its own options screen. */
class FullScreenToolScope(
    val inputs: List<PickedFile>,
    /** The validation or run error the scaffold would show under the options; null when none. */
    val error: String?,
    /** The scaffold's primary action: validates, then runs the tool and shows progress and the result. */
    val run: () -> Unit,
    /** Leaves the tool (the scaffold's back arrow). */
    val leave: () -> Unit,
    /** Clears [error]. */
    val dismissError: () -> Unit
)

/** Helpers passed to [ToolSession.run]. */
class ToolRunContext(val context: Context, private val onProgress: (Float?) -> Unit) {
    /** Report progress in 0f..1f; null returns to an indeterminate indicator. Thread-safe. */
    fun reportProgress(fraction: Float?) = onProgress(fraction?.coerceIn(0f, 1f))

    /** Copies a picked file to the app cache so native code can read it by path. */
    fun copyToCache(file: PickedFile): File {
        val dir = File(context.cacheDir, "tool_inputs").apply { mkdirs() }
        val target = File(dir, "${System.nanoTime()}_${file.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")}")
        try {
            context.contentResolver.openInputStream(file.uri)?.use { i -> target.outputStream().use { i.copyTo(it) } }
                ?: userError(AppText.get(R.string.err_read_named, file.name))
        } catch (e: Throwable) {
            target.delete()
            throw e
        }
        return target
    }

    /** Copies all [files] to the cache; if one fails, the copies already made are deleted. */
    fun copyAllToCache(files: List<PickedFile>, onEach: (Int) -> Unit = {}): List<File> =
        mapOrCleanup(files.withIndex().toList(), { (i, f) -> onEach(i); copyToCache(f) }) { it.delete() }

    /**
     * Publishes all [staged] files to Download/PDFReader only when every one succeeds; if publishing
     * fails midway, outputs already published are deleted. Staged files are not deleted here.
     */
    fun publishAll(staged: List<StagedOutput>, onEach: (Int) -> Unit = {}): List<OutputEntry> =
        publishAllOrRollback(staged.withIndex().toList(), { (i, s) ->
            onEach(i); saveOutput(s.file, s.baseName, s.suffix, s.extension)
        }) { OutputStore.delete(context, it) }

    /** A fresh temp file in the cache for native code to write into; hand it to [saveOutput]. */
    fun newTempFile(extension: String = "pdf"): File =
        File(File(context.cacheDir, "tool_tmp").apply { mkdirs() }, "${System.nanoTime()}.$extension")

    /** Stores [source] in Download/PDFReader as `<base>_<suffix>.<extension>` and returns the entry. */
    fun saveOutput(source: File, baseName: String, suffix: String, extension: String = "pdf"): OutputEntry =
        OutputStore.save(context, source, baseName, suffix, extension)
}

/** An output written to a temp location, not yet visible to the user. */
class StagedOutput(val file: File, val baseName: String, val suffix: String, val extension: String)

/** Registry of runnable tools, keyed by [ToolRunner.toolId]. */
object ToolRegistry {
    private val runners = mutableMapOf<String, ToolRunner>()

    fun register(runner: ToolRunner) {
        runners[runner.toolId] = runner
    }

    /** A tool is launchable only if flagged implemented and registered. */
    fun runnerFor(tool: ToolDef): ToolRunner? = if (tool.implemented) runners[tool.id] else null

    init {
        register(MergeRunner)
        register(SplitRunner)
        register(RotateRunner)
        register(DeletePagesRunner)
        register(ReorderPagesRunner)
        register(ExtractPagesRunner)
        register(CompressRunner)
        register(ImageToPdfRunner)
        register(PdfToImageRunner)
        register(ExtractImagesRunner)
        register(GrayscaleRunner)
        register(EditTextRunner)
        register(WatermarkRunner)
        register(PageNumbersRunner)
        register(CropRunner)
        register(ResizeRunner)
        register(FlattenRunner)
        register(SignRunner)
        register(AnnotateRunner)
        register(ProtectRunner)
        register(UnlockRunner)
        register(RedactRunner)
        register(MetadataRunner)
        // T10+: further ToolRegistry.register(...) calls go here.
    }
}

internal enum class Step { PICK, OPTIONS, RUNNING, RESULT }

/**
 * True when the session draws the whole screen itself (its own top bar and run action) instead of the
 * scaffold's top bar, file row, «Change selection» and run button: only on the options step of a session
 * with [ToolSession.fullScreenOptions]. Picker, progress and result keep the scaffold for every tool.
 */
internal fun usesSessionChrome(step: Step, fullScreenOptions: Boolean): Boolean = fullScreenOptions && step == Step.OPTIONS

/**
 * Everything of one tool flow that must survive a configuration change (theme, locale…). Lives in
 * [com.pdfcraft.mobile.ui.ShellViewModel]; runs in its [scope] so a running job is not cancelled either.
 */
class ToolFlowState(val tool: ToolDef, val runner: ToolRunner, val scope: CoroutineScope) {
    val session: ToolSession = runner.createSession()
    internal var step by mutableStateOf(Step.PICK)
    var inputs by mutableStateOf<List<PickedFile>>(emptyList())
    var error by mutableStateOf<String?>(null)
    var progress by mutableFloatStateOf(-1f)
    var outputs by mutableStateOf<List<OutputEntry>>(emptyList())
    var appendOnPick = false

    /** Starts the flow with [files] already chosen (e.g. the document open in the reader), skipping the picker. */
    fun preload(files: List<PickedFile>) {
        inputs = files
        error = null
        step = stepAfterPreload(runner.input)
    }
}

/** Step a flow starts at when its input is preloaded: options for PDF inputs, the picker for images. */
internal fun stepAfterPreload(input: ToolInput): Step =
    if (input == ToolInput.IMAGES) Step.PICK else Step.OPTIONS

/**
 * Full-screen flow for one tool. [onOpenOutput] is called when the user taps "Abrir" on a result
 * (the shell opens PDFs in the viewer and images with the system).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolFlowScreen(
    state: ToolFlowState,
    onBack: () -> Unit,
    onOpenOutput: (OutputEntry) -> Unit,
    /** Opened from the reader with the document preloaded: Back on Options returns to the reader. */
    backFromOptionsCloses: Boolean = false
) {
    val tool = state.tool
    val runner = state.runner
    val session = state.session
    val context = LocalContext.current.applicationContext
    val uiContext = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by state::step
    var inputs by state::inputs
    var error by state::error
    var progress by state::progress
    val outputs = state.outputs
    var saveTarget by remember { mutableStateOf<OutputEntry?>(null) }

    fun onPicked(uris: List<Uri>) {
        val append = state.appendOnPick
        state.appendOnPick = false
        if (uris.isEmpty()) return
        scope.launch {
            val picked = withContext(Dispatchers.IO) {
                uris.map { u ->
                    PickedFile(u, PdfFileHelper.getFileName(uiContext, u), sizeOf(uiContext, u))
                }
            }
            inputs = if (append) appendNew(session.currentInputs(inputs), picked) { it.uri } else picked
            error = null
            step = Step.OPTIONS
        }
    }

    val pickSingle = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
        onPicked(listOfNotNull(u))
    }
    val pickMulti = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l ->
        onPicked(l)
    }
    val saveLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { dest ->
        val src = saveTarget
        saveTarget = null
        if (dest != null && src != null) {
            scope.launch {
                try {
                    withContext(Dispatchers.IO) { UriActions.copyUriToUri(context, src.uri, dest) }
                    android.widget.Toast.makeText(context, AppText.get(R.string.flow_copy_saved), android.widget.Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    android.widget.Toast.makeText(context, AppText.get(R.string.error_saving, friendlyError(e)), android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    fun launchPicker(append: Boolean = false) {
        state.appendOnPick = append
        if (runner.input.multiple) pickMulti.launch(runner.input.mimeTypes) else pickSingle.launch(runner.input.mimeTypes)
    }

    fun run() {
        val problem = session.validate(inputs)
        if (problem != null) {
            error = problem
            return
        }
        error = null
        progress = -1f
        step = Step.RUNNING
        state.scope.launch {
            try {
                val ctx = ToolRunContext(context) { progress = it ?: -1f }
                state.outputs = withContext(Dispatchers.IO) { session.run(ctx, inputs) }
                step = Step.RESULT
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = reportError("ToolFlow", e)
                step = Step.OPTIONS
            }
        }
    }

    val sessionChrome = usesSessionChrome(step, session.fullScreenOptions)
    // A full-screen session handles Back itself (see FullScreenToolScope.leave).
    BackHandler(enabled = !sessionChrome) {
        when (step) {
            Step.RUNNING -> Unit
            Step.OPTIONS -> if (backFromOptionsCloses) onBack() else step = Step.PICK
            else -> onBack()
        }
    }

    if (sessionChrome) {
        session.FullScreenOptions(FullScreenToolScope(inputs, error, ::run, onBack) { error = null })
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        TopAppBar(
            title = { Text(stringResource(tool.nameRes), fontWeight = FontWeight.SemiBold) },
            navigationIcon = {
                IconButton(onClick = onBack, enabled = step != Step.RUNNING) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
        )
        when (step) {
            Step.PICK -> Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                TonalIcon(tool.icon, size = 72)
                Spacer(Modifier.height(20.dp))
                Text(stringResource(tool.descRes), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(runner.input.promptRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))
                PillButton(stringResource(runner.input.pickLabelRes), onClick = { launchPicker() })
            }

            Step.OPTIONS -> Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (session.showsInputList) inputs.forEach { f -> FileRow(f.name, PdfFileHelper.formatFileSize(f.sizeBytes), runner.input == ToolInput.IMAGES) }
                if (runner.input.multiple && !session.showsInputList) {
                    // Same container/content roles as the run button (Button defaults: primary / onPrimary).
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        Button(
                            onClick = { launchPicker(append = true) },
                            shape = CircleShape,
                            modifier = Modifier.height(44.dp)
                        ) { Icon(Icons.Default.Add, contentDescription = stringResource(if (runner.input == ToolInput.IMAGES) R.string.flow_add_images else R.string.flow_add_pdf)) }
                    }
                } else {
                    TextButton(onClick = { launchPicker() }) { Text(stringResource(R.string.flow_change_selection)) }
                }
                session.Options(inputs)
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
                PillButton(stringResource(runner.runLabelRes), onClick = ::run)
            }

            Step.RUNNING -> Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (progress in 0f..1f) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                } else {
                    CircularProgressIndicator()
                }
                Spacer(Modifier.height(16.dp))
                Text(stringResource(R.string.flow_processing), style = MaterialTheme.typography.bodyLarge)
            }

            Step.RESULT -> Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(stringResource(R.string.flow_done_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            stringResource(R.string.flow_saved_in, stringResource(R.string.save_location)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                session.resultNote?.let { note ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                    ) {
                        Text(
                            note,
                            modifier = Modifier.padding(14.dp),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
                outputs.forEach { out ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            FileRow(out.name, PdfFileHelper.formatFileSize(out.sizeBytes), out.isImage)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { onOpenOutput(out) }) {
                                    Icon(Icons.Default.FileOpen, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.action_open))
                                }
                                OutlinedButton(onClick = { UriActions.share(context, out.uri, out.mimeType) }) {
                                    Icon(Icons.Default.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.action_share))
                                }
                            }
                            OutlinedButton(onClick = {
                                saveTarget = out
                                saveLauncher.launch(out.name)
                            }) {
                                Icon(Icons.Default.Save, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(stringResource(R.string.flow_save_copy))
                            }
                        }
                    }
                }
                PillButton(stringResource(R.string.flow_done_button), onClick = onBack)
            }
        }
    }
}

private fun sizeOf(context: Context, uri: Uri): Long = try {
    context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
} catch (_: Exception) {
    0L
}

/** Tonal rounded square holding an icon (primaryContainer). */
@Composable
fun TonalIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    size: Int = 40,
    container: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primaryContainer,
    content: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onPrimaryContainer
) {
    Box(
        modifier = Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(container),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = content, modifier = Modifier.size((size * 0.55f).dp))
    }
}

/** Primary full-width pill button. */
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        shape = CircleShape,
        modifier = modifier.fillMaxWidth().height(52.dp)
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun FileRow(name: String, meta: String, isImage: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TonalIcon(if (isImage) Icons.Default.Image else Icons.Default.Description)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (meta.isNotEmpty()) {
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
