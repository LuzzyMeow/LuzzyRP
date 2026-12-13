package me.rerere.rikkahub.data.craft

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CraftRunnerTest {
    private val command = CraftCommandSpec(
        id = "text.insert",
        params = buildJsonObject { put("text", "你好 \"Craft\"\n\$HOME") },
    )

    @Test
    fun `grid script and argv match help`() {
        val app = testApp(CraftApps.GRIDCRAFT, CraftAdapter.Grid, CraftScriptMode.JsonlEq)
        val script = buildCraftScript(app, listOf(command), "/workspace/in.xlsx", "/workspace/out.xlsx", null, null)!!
        assertEquals("commands.jsonl", script.fileName)
        assertEquals("text.insert={\"text\":\"你好 \\\"Craft\\\"\\n\$HOME\"}", script.script)
        assertEquals(
            listOf(
                "/craft/gridcraft/1/bin/gridcraft-cli", "run", "--in", "/workspace/in.xlsx",
                "--script", "/workspace/.craft/run/commands.jsonl", "--out", "/workspace/out.xlsx",
                "--print", "A1:D10",
            ),
            buildCraftInvocations(app, "/workspace/.craft/run/commands.jsonl", "/workspace/in.xlsx", "/workspace/out.xlsx", null, null, "A1:D10").single(),
        )
    }

    @Test
    fun `word uses top level file commands and save paths`() {
        val app = testApp(CraftApps.WORDCRAFT, CraftAdapter.Word, CraftScriptMode.JsonObject)
        val script = buildCraftScript(app, listOf(command), "/workspace/in.docx", "/workspace/out.docx", "/workspace/out.pdf", null)!!
        assertEquals(
            Json.parseToJsonElement(
                """{"file":"/workspace/in.docx","commands":[{"command":"text.insert","params":{"text":"你好 \"Craft\"\n${'$'}HOME"}}],"save":["/workspace/out.docx","/workspace/out.pdf"]}"""
            ),
            Json.parseToJsonElement(script.script),
        )
        assertEquals(
            listOf("/craft/wordcraft/1/bin/wordcraft-cli", "run", "--script", "/workspace/.craft/run/commands.json"),
            buildCraftInvocations(app, "/workspace/.craft/run/commands.json", "/workspace/in.docx", "/workspace/out.docx", "/workspace/out.pdf", null, null).single(),
        )
    }

    @Test
    fun `word creates a blank document and treats export as another save path`() {
        val app = testApp(CraftApps.WORDCRAFT, CraftAdapter.Word, CraftScriptMode.JsonObject)
        val script = buildCraftScript(app, listOf(command), null, null, "/workspace/out.txt", null)!!
        val root = Json.parseToJsonElement(script.script) as JsonObject
        val commands = root["commands"] as JsonArray
        assertEquals("file.new", (commands[0] as JsonObject)["command"]!!.toString().removeSurrounding("\""))
        assertEquals(Json.parseToJsonElement("""["/workspace/out.txt"]"""), root["save"])
        assertFalse(root.containsKey("file"))
    }

    @Test
    fun `pdf script opens before commands and saves last`() {
        val app = testApp(CraftApps.PDFCRAFT, CraftAdapter.Pdf, CraftScriptMode.JsonArray)
        val script = buildCraftScript(app, listOf(CraftCommandSpec("page_rotate", buildJsonObject { put("degrees", 90) })), "/workspace/in.pdf", "/workspace/out.pdf", null, null, setOf("page_rotate"))!!
        assertEquals(
            Json.parseToJsonElement(
                """[{"tool":"doc_open","args":{"path":"/workspace/in.pdf"}},{"tool":"page_rotate","args":{"degrees":90,"doc":1}},{"tool":"doc_save","args":{"doc":1,"path":"/workspace/out.pdf","full":true}}]"""
            ),
            Json.parseToJsonElement(script.script),
        )
        assertEquals(
            listOf("/craft/pdfcraft/1/pdfcraft-cli", "run", "--script", "/workspace/.craft/run/steps.json"),
            buildCraftInvocations(app, "/workspace/.craft/run/steps.json", "/workspace/in.pdf", "/workspace/out.pdf", null, null, null).single(),
        )
    }

    @Test
    fun `pdf injects doc only into commands that declare it`() {
        val app = testApp(CraftApps.PDFCRAFT, CraftAdapter.Pdf, CraftScriptMode.JsonArray)
        val script = buildCraftScript(
            app,
            listOf(
                CraftCommandSpec("doc_list"),
                CraftCommandSpec("page_rotate", buildJsonObject { put("degrees", 90) }),
            ),
            null,
            null,
            null,
            null,
            setOf("page_rotate"),
        )!!
        val steps = Json.parseToJsonElement(script.script) as JsonArray
        assertEquals(Json.parseToJsonElement("""{"tool":"doc_list","args":{}}"""), steps[0])
        assertEquals(Json.parseToJsonElement("""{"tool":"page_rotate","args":{"degrees":90,"doc":1}}"""), steps[1])
    }

    @Test
    fun `pdf export only appends doc save for pdf`() {
        val app = testApp(CraftApps.PDFCRAFT, CraftAdapter.Pdf, CraftScriptMode.JsonArray)
        val script = buildCraftScript(
            app,
            listOf(CraftCommandSpec("page_rotate", buildJsonObject { put("degrees", 90) })),
            "/workspace/in.pdf",
            null,
            "/workspace/out.pdf",
            null,
        )!!
        val steps = Json.parseToJsonElement(script.script) as JsonArray
        assertEquals(3, steps.size)
        assertEquals("doc_save", (steps.last() as JsonObject)["tool"]!!.toString().removeSurrounding("\""))
        val error = runCatching {
            buildCraftScript(app, emptyList(), null, null, "/workspace/out.png", null)
        }.exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("只支持 .pdf"))
    }

    @Test
    fun `deck command file and export flags match help`() {
        val app = testApp(CraftApps.DECKCRAFT, CraftAdapter.Deck, CraftScriptMode.CmdFile)
        val script = buildCraftScript(app, listOf(command), null, "/workspace/out.pptx", "/workspace/out.pdf", null)!!
        assertEquals("commands.txt", script.fileName)
        assertEquals("text.insert={\"text\":\"你好 \\\"Craft\\\"\\n\$HOME\"}", script.script)
        assertEquals(
            listOf(
                "/craft/deckcraft/1/bin/deckcraft-cli", "run", "--cmd-file", "/workspace/.craft/run/commands.txt",
                "--save", "/workspace/out.pptx", "--export", "/workspace/out.pdf",
                "--export-params", """{"all":true}""",
            ),
            buildCraftInvocations(app, "/workspace/.craft/run/commands.txt", null, "/workspace/out.pptx", "/workspace/out.pdf", buildJsonObject { put("all", true) }, null).single(),
        )
    }

    @Test
    fun `film export media runs in the same process`() {
        val app = testApp(CraftApps.FILMCRAFT, CraftAdapter.Film, CraftScriptMode.JsonlIdParams)
        val exportParams = buildJsonObject { put("format", "h264"); put("quality", 80); put("audio", false); put("crf", 20) }
        val script = buildCraftScript(app, listOf(CraftCommandSpec("file.newProject")), null, "/workspace/out.fcproj", "/workspace/out.mp4", exportParams)!!
        assertEquals(
            """{"id":"file.newProject","params":{}}""" + "\n" +
                """{"id":"file.exportMedia","params":{"format":"h264","quality":80,"audio":false,"crf":20,"path":"/workspace/out.mp4"}}""",
            script.script,
        )
        val invocations = buildCraftInvocations(
            app, "/workspace/.craft/run/commands.jsonl", null, "/workspace/out.fcproj", "/workspace/out.mp4",
            exportParams, null,
        )
        assertEquals(1, invocations.size)
        assertEquals(
            listOf("/craft/filmcraft/1/bin/filmcraft-cli", "run", "/workspace/.craft/run/commands.jsonl", "--save-as", "/workspace/out.fcproj"),
            invocations.single(),
        )
    }

    @Test
    fun `film export without save does not create a second process`() {
        val app = testApp(CraftApps.FILMCRAFT, CraftAdapter.Film, CraftScriptMode.JsonlIdParams)
        val invocations = buildCraftInvocations(
            app, "/workspace/.craft/run/commands.jsonl", null, null, "/workspace/out.mp4", null, null,
        )
        assertEquals(1, invocations.size)
        assertFalse(invocations.single().contains("--save-as"))
    }

    @Test
    fun `sound script and save bounce flags match help`() {
        val app = testApp(CraftApps.SOUNDCRAFT, CraftAdapter.Sound, CraftScriptMode.LinesIdJson)
        val script = buildCraftScript(app, listOf(command), null, "/workspace/out.scraft", "/workspace/out.wav", null)!!
        assertEquals("commands.txt", script.fileName)
        assertEquals("text.insert {\"text\":\"你好 \\\"Craft\\\"\\n\$HOME\"}", script.script)
        assertEquals(
            listOf(
                "/craft/soundcraft/1/bin/soundcraft-cli", "script", "/workspace/.craft/run/commands.txt",
                "--save", "/workspace/out.scraft", "--bounce", "/workspace/out.wav",
            ),
            buildCraftInvocations(app, "/workspace/.craft/run/commands.txt", null, "/workspace/out.scraft", "/workspace/out.wav", null, null).single(),
        )
    }

    @Test
    fun `photo argv follows verified repeated cmd params order`() {
        val app = testApp(CraftApps.PHOTOCRAFT, CraftAdapter.Photo, CraftScriptMode.Argv)
        val second = CraftCommandSpec("file.new")
        assertEquals(
            listOf(
                "run", "/workspace/in.png", "--cmd", "text.insert", "--params", """{"text":"你好 \"Craft\"\n${'$'}HOME"}""",
                "--cmd", "file.new", "--params", "{}", "--out", "/workspace/out.png",
            ),
            buildPhotoCraftArgs(app, listOf(command, second), "/workspace/in.png", "/workspace/out.png"),
        )
        assertEquals(
            listOf("run", "--new", "{}", "--cmd", "file.new", "--params", "{}", "--out", "/workspace/out.png"),
            buildPhotoCraftArgs(app, listOf(second), null, "/workspace/out.png"),
        )
        assertTrue(app.experimental)
        assertEquals(null, buildCraftScript(app, listOf(second), null, "/workspace/out.png", null, null))
    }

    @Test
    fun `photo rejects export and missing output clearly`() {
        val app = testApp(CraftApps.PHOTOCRAFT, CraftAdapter.Photo, CraftScriptMode.Argv)
        val missing = runCatching { buildPhotoCraftArgs(app, listOf(command), null, null) }.exceptionOrNull()
        assertTrue(missing?.message.orEmpty().contains("experimental"))
        val export = runCatching {
            buildCraftInvocations(app, null, null, "/workspace/out.png", "/workspace/out.jpg", null, null)
        }.exceptionOrNull()
        assertTrue(export?.message.orEmpty().contains("experimental"))
    }
}

internal fun testApp(id: String, adapter: CraftAdapter, scriptMode: CraftScriptMode): CraftApp {
    val cli = id.removeSuffix("craft") + "craft-cli"
    return CraftApp(
        id = id,
        name = id,
        adapter = adapter,
        scriptMode = scriptMode,
        cli = cli,
        archiveEntry = if (id == CraftApps.PDFCRAFT) "pdfcraft-cli" else "bin/$cli",
        version = "1",
        experimental = id == CraftApps.PHOTOCRAFT,
    )
}
