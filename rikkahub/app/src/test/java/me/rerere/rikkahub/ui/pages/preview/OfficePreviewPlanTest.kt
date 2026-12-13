package me.rerere.rikkahub.ui.pages.preview

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import me.rerere.rikkahub.data.craft.CraftApps
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfficePreviewPlanTest {
    @Test
    fun deckExportsAllSlidesThroughCli() {
        val plan = buildOfficePreviewPlan(CraftApps.DECKCRAFT, "/workspace/.preview/job/input.pptx", "/workspace/.preview/job/output.pdf")
        assertTrue(plan.commands.isEmpty())
        assertEquals("/workspace/.preview/job/output.pdf", plan.exportPath)
        assertEquals(JsonPrimitive(true), plan.exportParams!!.jsonObject["all"])
    }

    @Test
    fun gridExportsEverySheetWithCommand() {
        val plan = buildOfficePreviewPlan(CraftApps.GRIDCRAFT, "/workspace/.preview/job/input.xlsx", "/workspace/.preview/job/output.pdf")
        assertNull(plan.exportPath)
        val command = plan.commands.single()
        assertEquals("file.exportPdf", command.id)
        assertEquals("/workspace/.preview/job/output.pdf", command.params.jsonObject["path"]!!.jsonPrimitive.content)
        assertEquals("all", command.params.jsonObject["sheets"]!!.jsonPrimitive.content)
    }

    @Test
    fun wordOpensInputAndExportsPdf() {
        val plan = buildOfficePreviewPlan(CraftApps.WORDCRAFT, "/workspace/.preview/job/input.docx", "/workspace/.preview/job/output.pdf")
        assertTrue(plan.commands.isEmpty())
        assertEquals("/workspace/.preview/job/output.pdf", plan.exportPath)
        assertEquals(CraftApps.WORDCRAFT, officePreviewAppId("doc"))
        assertEquals(CraftApps.GRIDCRAFT, officePreviewAppId("xls"))
        assertEquals(CraftApps.DECKCRAFT, officePreviewAppId("ppt"))
        assertNull(officePreviewAppId("exe"))
    }

    @Test
    fun htmlSanitizerRemovesActiveContentAndUnsafeUrls() {
        val clean = sanitizePreviewHtml(
            """<div onclick="evil()">Hi<script>evil()</script><iframe src="https://x"></iframe><a href="java&#x73;cript:evil()">bad</a><img src="https://example.com/a.png" onerror="evil()"><img src="data:image/png;base64,AA"></div>""",
        )
        assertFalse(clean.contains("script", true))
        assertFalse(clean.contains("iframe", true))
        assertFalse(clean.contains("onclick", true))
        assertFalse(clean.contains("onerror", true))
        assertFalse(clean.contains("javascript:", true))
        assertTrue(clean.contains("https://example.com/a.png"))
        assertTrue(clean.contains("data:image/png;base64,AA"))
    }

    @Test
    fun imageSamplingNeverExceedsMaximumDimension() {
        assertEquals(1, imageSampleSize(4096, 4096))
        assertEquals(2, imageSampleSize(8192, 4096))
        assertEquals(4, imageSampleSize(16000, 9000))
        assertFalse(pseudoWaveform("song").any { it !in 12..56 })
        assertEquals(pseudoWaveform("song"), pseudoWaveform("song"))
    }
}
