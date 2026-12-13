package me.rerere.rikkahub.data.craft

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CraftCatalogTest {
    @Test
    fun `parses grid word film and sound json arrays`() {
        val raw = """[{"id":"file.new","label":"New","params":"{path?: string}"}]"""
        listOf(
            testApp(CraftApps.GRIDCRAFT, CraftAdapter.Grid, CraftScriptMode.JsonlEq),
            testApp(CraftApps.WORDCRAFT, CraftAdapter.Word, CraftScriptMode.JsonObject),
            testApp(CraftApps.FILMCRAFT, CraftAdapter.Film, CraftScriptMode.JsonlIdParams),
            testApp(CraftApps.SOUNDCRAFT, CraftAdapter.Sound, CraftScriptMode.LinesIdJson),
        ).forEach { app ->
            assertEquals(listOf(CraftCommandEntry("file.new", "New", "{path?: string}")), parseCraftCatalog(raw, app))
        }
    }

    @Test
    fun `parses pdf null command name and full input schema`() {
        val raw = """[{"command":null,"name":"doc_save","description":"Save","input_schema":{"type":"object","properties":{"path":{"type":"string"},"doc":{"type":"integer"}},"required":["doc"]}},{"command":"file.open","name":"doc_open","description":"Open","input_schema":{"type":"object","properties":{"path":{"type":"string"}}}}]"""
        val entries = parseCraftCatalog(raw, testApp(CraftApps.PDFCRAFT, CraftAdapter.Pdf, CraftScriptMode.JsonArray))
        assertEquals(listOf("doc_save", "doc_open"), entries.map { it.id })
        assertEquals(listOf("Save", "Open"), entries.map { it.label })
        assertTrue(entries[0].params.contains("\"properties\""))
        assertTrue(entries[0].params.contains("\"path\""))
        assertTrue(entries[0].params.contains("\"required\""))
    }

    @Test
    fun `declaresParam reads json schema declarations only`() {
        val docSave = CraftCommandEntry("doc_save", "Save", """{"type":"object","properties":{"doc":{"type":"integer"},"path":{"type":"string"}}}""")
        val docList = CraftCommandEntry("doc_list", "List", """{"type":"object","properties":{}}""")
        val prose = CraftCommandEntry("edit.goto", "Go To", """{"page"?: n, "paragraph"?: n}""")
        assertTrue(docSave.declaresParam("doc"))
        assertFalse(docList.declaresParam("doc"))
        assertTrue(prose.declaresParam("doc"))
    }

    @Test
    fun `parses deck em dash lines and bom`() {
        val raw = "\uFEFFfile.new — New Presentation: {blank?: bool}\r\nfile.export – Export…: {path, all?: bool}\r\n"
        val entries = parseCraftCatalog(raw, testApp(CraftApps.DECKCRAFT, CraftAdapter.Deck, CraftScriptMode.CmdFile))
        assertEquals(
            listOf(
                CraftCommandEntry("file.new", "New Presentation", "{blank?: bool}"),
                CraftCommandEntry("file.export", "Export…", "{path, all?: bool}"),
            ),
            entries,
        )
    }

    @Test
    fun `parses deck dash variants and empty catalogs`() {
        val raw = "file.new - New: {blank?: bool}\r\nfile.save – Save: {path}"
        val entries = parseCraftCatalog(raw, testApp(CraftApps.DECKCRAFT, CraftAdapter.Deck, CraftScriptMode.CmdFile))
        assertEquals(listOf("file.new", "file.save"), entries.map { it.id })
        assertTrue(parseCraftCatalog("", testApp(CraftApps.PDFCRAFT, CraftAdapter.Pdf, CraftScriptMode.JsonArray)).isEmpty())
    }

    @Test
    fun `parses wrapped catalogs and sound text fallback`() {
        val wrapped = parseCraftCatalog(
            """{"commands":[{"id":"session.new","label":"New","params":"{name?: string}"}]}""",
            testApp(CraftApps.SOUNDCRAFT, CraftAdapter.Sound, CraftScriptMode.LinesIdJson),
        )
        assertEquals(listOf("session.new"), wrapped.map { it.id })
        val text = parseCraftCatalog(
            "session.new                          New...                             File\nfile.bounce_mix                      Bounce Mix...                      File",
            testApp(CraftApps.SOUNDCRAFT, CraftAdapter.Sound, CraftScriptMode.LinesIdJson),
        )
        assertEquals(listOf("session.new", "file.bounce_mix"), text.map { it.id })
        assertEquals("New...", text[0].label)
        assertTrue(parseCraftCatalog("not json", testApp(CraftApps.SOUNDCRAFT, CraftAdapter.Sound, CraftScriptMode.LinesIdJson)).isEmpty())
    }

    @Test
    fun `ignores malformed catalog rows without dropping valid rows`() {
        val raw = """[null,{"description":"missing id"},{"id":"ok","label":"OK","params":"{}"}]"""
        assertEquals(listOf(CraftCommandEntry("ok", "OK", "{}")), parseCraftCatalog(raw, testApp(CraftApps.GRIDCRAFT, CraftAdapter.Grid, CraftScriptMode.JsonlEq)))
        assertTrue(parseCraftCatalog("not json", testApp(CraftApps.GRIDCRAFT, CraftAdapter.Grid, CraftScriptMode.JsonlEq)).isEmpty())
    }

    @Test
    fun `near suggestions use edit distance`() {
        val known = listOf(
            CraftCommandEntry("file.exportPdf", "Export PDF", "{}"),
            CraftCommandEntry("file.save", "Save", "{}"),
            CraftCommandEntry("text.insert", "Insert", "{}"),
        )
        assertEquals(listOf("file.exportPdf", "file.save"), nearestCraftCommandIds("file.exportPd", known))
        assertTrue(nearestCraftCommandIds("zzzzzzzz", known).isEmpty())
    }

    @Test
    fun `new manifest contract fields decode with backward compatible defaults`() {
        val old = Json.decodeFromString<CraftApp>("""{"id":"x","name":"X","adapter":"grid","scriptMode":"jsonl_eq","cli":"x","archiveEntry":"x","version":"1"}""")
        assertEquals(null, old.openCommand)
        assertEquals(false, old.supportsStdin)
        assertEquals(false, old.experimental)
        val app = Json.decodeFromString<CraftApp>("""{"id":"x","name":"X","adapter":"word","scriptMode":"json_object","cli":"x","archiveEntry":"x","version":"1","openCommand":"file.open","saveCommand":"file.save","exportCommand":"file.exportPdf","supportsStdin":true,"experimental":true}""")
        assertEquals("file.open", app.openCommand)
        assertEquals("file.save", app.saveCommand)
        assertEquals("file.exportPdf", app.exportCommand)
        assertTrue(app.supportsStdin)
        assertTrue(app.experimental)
    }
}
