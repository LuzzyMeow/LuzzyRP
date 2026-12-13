package me.rerere.rikkahub.data.craft

import me.rerere.rikkahub.data.ai.tools.craft.buildCraftCatalogPrompt
import me.rerere.rikkahub.data.ai.tools.craft.craftDecisionTable
import me.rerere.rikkahub.data.ai.tools.craft.readOps
import me.rerere.rikkahub.data.ai.tools.craft.validateCraftCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CraftToolsContractTest {
    @Test
    fun `read ops match the verified CLI contract`() {
        assertEquals(
            mapOf(
                CraftApps.GRIDCRAFT to setOf("info", "cat", "eval", "render"),
                CraftApps.WORDCRAFT to setOf("info", "text", "render"),
                CraftApps.PDFCRAFT to setOf("info", "text", "render", "inspect", "ocr"),
                CraftApps.DECKCRAFT to setOf("info", "inspect", "render"),
                CraftApps.FILMCRAFT to setOf("probe", "inspect"),
                CraftApps.SOUNDCRAFT to setOf("info", "probe"),
                CraftApps.PHOTOCRAFT to setOf("info"),
            ),
            readOps,
        )
        assertFalse("text" in readOps.getValue(CraftApps.GRIDCRAFT))
        assertFalse("inspect" in readOps.getValue(CraftApps.WORDCRAFT))
        assertTrue("ocr" in readOps.getValue(CraftApps.PDFCRAFT))
        assertTrue("probe" in readOps.getValue(CraftApps.SOUNDCRAFT))
    }

    @Test
    fun `command validation rejects empty catalogs and suggests unknown ids`() {
        val app = testApp(CraftApps.GRIDCRAFT, CraftAdapter.Grid, CraftScriptMode.JsonlEq)
        val empty = runCatching { validateCraftCommands(app, emptyList(), listOf(CraftCommandSpec("eval"))) }.exceptionOrNull()
        assertTrue(empty?.message.orEmpty().contains("无法读取"))
        val known = listOf(CraftCommandEntry("cell.set", "Set cell", "{}"), CraftCommandEntry("cat", "Read", "{}"))
        validateCraftCommands(app, known, listOf(CraftCommandSpec("cat")))
        val unknown = runCatching {
            validateCraftCommands(app, known, listOf(CraftCommandSpec("cell.st")))
        }.exceptionOrNull()
        assertTrue(unknown?.message.orEmpty().contains("cell.set"))
    }

    @Test
    fun `system prompt contains decision table and stays bounded`() {
        val prompt = buildCraftCatalogPrompt(
            listOf(testApp(CraftApps.WORDCRAFT, CraftAdapter.Word, CraftScriptMode.JsonObject))
        )
        craftDecisionTable.forEach { assertTrue(prompt.contains(it)) }
        assertTrue(prompt.contains("<craft_apps>"))
        assertTrue(prompt.toByteArray().size <= 2048)
        assertEquals("", buildCraftCatalogPrompt(emptyList()))
    }
}
