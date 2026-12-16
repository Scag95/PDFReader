package com.pdfcraft.mobile.ui.tools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which chrome the tool flow draws: the scaffold's, or the session's own full-screen options (S11). */
class ToolChromeTest {
    @Test fun defaultToolsAlwaysUseTheScaffoldChrome() {
        for (step in Step.values()) assertFalse(usesSessionChrome(step, fullScreenOptions = false))
    }

    @Test fun fullScreenSessionsDrawOnlyTheirOptionsStep() {
        assertTrue(usesSessionChrome(Step.OPTIONS, fullScreenOptions = true))
        assertFalse(usesSessionChrome(Step.PICK, fullScreenOptions = true))
        assertFalse(usesSessionChrome(Step.RUNNING, fullScreenOptions = true))
        assertFalse(usesSessionChrome(Step.RESULT, fullScreenOptions = true))
    }

    @Test fun sessionsDefaultToTheScaffoldOptions() {
        val session = object : ToolSession {
            override suspend fun run(ctx: ToolRunContext, inputs: List<PickedFile>) = emptyList<com.pdfcraft.mobile.util.OutputEntry>()
        }
        assertFalse(session.fullScreenOptions)
    }
}
