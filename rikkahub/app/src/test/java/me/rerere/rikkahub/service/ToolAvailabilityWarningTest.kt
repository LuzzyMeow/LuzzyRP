package me.rerere.rikkahub.service

import me.rerere.ai.core.Tool
import me.rerere.ai.provider.Model
import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolAvailabilityWarningTest {
    private fun tool(name: String) = Tool(
        name = name,
        description = name,
        execute = { listOf(UIMessagePart.Text("ok")) },
    )

    @Test
    fun warnsForConfiguredLocalToolsWhenModelCannotCallTools() {
        assertTrue(shouldWarnToolsUnavailable(Model(), listOf(tool("rp_grep"))))
    }

    @Test
    fun doesNotWarnForDisplayOnlyTools() {
        assertFalse(
            shouldWarnToolsUnavailable(
                Model(),
                listOf(tool("show_image"), tool("present_file")),
            )
        )
    }
}
