package me.rerere.rikkahub.data.ai.rtk

import me.rerere.ai.ui.UIMessagePart
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.rikkahub.utils.JsonInstant

class RtkToolAdapterTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `shell json keeps keys and compresses stdout`() {
        val noisy = "\u001B[31m" + "same line\n".repeat(300)
        val input = """{"exitCode":0,"stdout":${JsonInstant.encodeToString(kotlinx.serialization.json.JsonPrimitive(noisy))},"stderr":""}"""
        val result = RtkToolAdapter.compress(
            "workspace_shell",
            listOf(UIMessagePart.Text(input)),
            spillDir = null,
        )
        assertEquals(1, result.parts.size)
        val text = (result.parts.single() as UIMessagePart.Text).text
        val root = JsonInstant.parseToJsonElement(text).jsonObject
        assertEquals("0", root["exitCode"]?.jsonPrimitive?.content)
        assertTrue(root["rtk"]?.jsonPrimitive?.content == "compressed")
        assertTrue(text.length < input.length)
    }

    @Test
    fun `search web is untouched`() {
        val input = """{"results":[${"x".repeat(600)}]}"""
        val result = RtkToolAdapter.compress("search_web", listOf(UIMessagePart.Text(input)), null)
        assertEquals(input, (result.parts.single() as UIMessagePart.Text).text)
        assertEquals(null, result.report)
    }

    @Test
    fun `large compressed text spills original`() {
        val input = "same line\n".repeat(1000)
        val spill = tempFolder.newFolder("tool_outputs")
        val result = RtkToolAdapter.compress(
            "mcp_test_tool",
            listOf(UIMessagePart.Text(input)),
            spillDir = spill,
        )
        val text = (result.parts.single() as UIMessagePart.Text).text
        assertTrue(result.originalPath != null)
        assertTrue(text.contains("/tool_outputs/"))
        assertTrue(spill.listFiles()?.isNotEmpty() == true)
    }
}
