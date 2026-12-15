package me.rerere.rikkahub.ui.components.message.tools

import org.junit.Assert.assertEquals
import org.junit.Test

class ToolUIHelperTest {
    @Test
    fun `hides rtk compression hint from visible output`() {
        val output = """
            [rtk] output compressed; full text: /tool_outputs/result.txt
            Use workspace_shell: cat /tool_outputs/result.txt
            compressed output
        """.trimIndent()

        assertEquals("compressed output", output.withoutRtkCompressionStatus())
    }

    @Test
    fun `keeps ordinary output unchanged`() {
        assertEquals("ordinary output", "ordinary output".withoutRtkCompressionStatus())
    }
}
