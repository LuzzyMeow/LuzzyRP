package me.rerere.rikkahub.data.craft

import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CraftPathTest {
    @Test
    fun `accepts canonical workspace files including spaces and unicode`() {
        listOf("/workspace/a.docx", "/workspace/sub dir/你好.png", "/workspace/.craft/run/steps.json").forEach {
            assertEquals(it, validateWorkspacePath(it, "path"))
        }
    }

    @Test
    fun `rejects paths outside workspace and non canonical segments`() {
        listOf(
            "", "/workspace", "workspace/a.pdf", "/workspace-other/a.pdf", "/craft/a.pdf",
            "/workspace/../a.pdf", "/workspace/sub/../../a.pdf", "/workspace/./a.pdf",
            "/workspace//a.pdf", "/workspace/sub/", "/workspace\\a.pdf", "/workspace/a\u0000.pdf",
            "/workspace/a\n.pdf", "/workspace/a\r.pdf", "/workspace/a\t.pdf",
        ).forEach { path ->
            val error = runCatching { validateWorkspacePath(path, "open") }.exceptionOrNull()
            assertTrue("should reject $path", error is IllegalArgumentException)
        }
    }

    @Test
    fun `validates paths nested in command and export params`() {
        val valid = buildJsonObject {
            putJsonObject("options") {
                put("path", "/workspace/sub/out.png")
                putJsonArray("items") {
                    add(buildJsonObject { put("output", "/workspace/sub/item.png") })
                }
            }
        }
        validateCraftRequestPaths(emptyList(), null, null, null, valid)
        val invalid = buildJsonObject {
            putJsonArray("items") {
                add(buildJsonObject { put("path", "/etc/passwd") })
            }
        }
        val error = runCatching { validateCraftRequestPaths(emptyList(), null, null, null, invalid) }.exceptionOrNull()
        assertTrue("expected nested path rejection, got $error", error is IllegalArgumentException)
    }

    @Test
    fun `validates open save and export extensions against the app`() {
        val word = testApp(CraftApps.WORDCRAFT, CraftAdapter.Word, CraftScriptMode.JsonObject).copy(
            formatsRead = listOf("docx", "pdf"),
            formatsWrite = listOf("docx", "pdf"),
        )
        assertEquals("/workspace/in.DOCX", validateCraftPath(word, "open", "/workspace/in.DOCX"))
        assertEquals("/workspace/out.pdf", validateCraftPath(word, "save", "/workspace/out.pdf"))
        assertEquals("/workspace/out.pdf", validateCraftPath(word, "export", "/workspace/out.pdf"))
        listOf("open" to "/workspace/in.xlsx", "save" to "/workspace/out.xlsx", "export" to "/workspace/out.exe").forEach { (kind, path) ->
            val error = runCatching { validateCraftPath(word, kind, path) }.exceptionOrNull()
            assertTrue(error?.message.orEmpty().contains("formatsRead") || error?.message.orEmpty().contains("formatsWrite"))
        }
        val noExtension = runCatching { validateCraftPath(word, "save", "/workspace/out") }.exceptionOrNull()
        assertTrue(noExtension is IllegalArgumentException)
    }
}
