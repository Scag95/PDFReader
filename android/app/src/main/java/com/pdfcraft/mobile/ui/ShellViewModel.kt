package com.pdfcraft.mobile.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.pdfcraft.mobile.ui.tools.PickedFile
import com.pdfcraft.mobile.ui.tools.ToolDef
import com.pdfcraft.mobile.ui.tools.ToolFlowState
import com.pdfcraft.mobile.ui.tools.ToolRunner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Navigation + tool-flow state that survives configuration changes (theme switch, rotation…). */
class ShellViewModel : ViewModel() {
    var tab by mutableStateOf(AppTab.HOME)
    var activeTool by mutableStateOf<ToolDef?>(null)
        private set
    var flow by mutableStateOf<ToolFlowState?>(null)
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** True when the flow was opened from the reader's «Editar» sheet: Back returns to the open document. */
    var fromReader by mutableStateOf(false)
        private set

    fun openTool(tool: ToolDef, runner: ToolRunner, preload: List<PickedFile>? = null) {
        if (flow?.tool?.id == tool.id) return
        flow?.session?.release()
        activeTool = tool
        fromReader = preload != null
        flow = ToolFlowState(tool, runner, scope).also { if (preload != null) it.preload(preload) }
    }

    fun closeTool() {
        flow?.session?.release()
        flow = null
        activeTool = null
        fromReader = false
    }

    override fun onCleared() {
        flow?.session?.release()
        scope.cancel()
    }
}
