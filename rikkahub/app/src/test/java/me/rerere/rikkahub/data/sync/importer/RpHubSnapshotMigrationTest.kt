package me.rerere.rikkahub.data.sync.importer

import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.ui.components.message.normalizeCotMessageParts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RpHubSnapshotMigrationTest {
    @Test
    fun extractsCotFromContent() {
        val (main, cot) = RpHubSnapshotMigration.splitCotForImport(
            """
            <cot>
            分析过程
            </cot>
            【第1日 21时】

            <div style="display:block">面板</div>
            """.trimIndent()
        )

        assertEquals("【第1日 21时】\n\n<div style=\"display:block\">面板</div>", main)
        assertEquals("分析过程", cot)
    }

    @Test
    fun extractsMultipleCotBlocksAndUnclosedTail() {
        val (main, cot) = RpHubSnapshotMigration.splitCotForImport(
            "前文<thinking>第一段</thinking>中间<cot>第二段</cot>后文"
        )

        assertEquals("前文中间后文", main)
        assertEquals("第一段\n\n第二段", cot)
    }

    @Test
    fun movesLegacyReasoningBeforeTextAndStripsCot() {
        val parts = listOf(
            UIMessagePart.Text("<cot>旧思考</cot>\n正文"),
            UIMessagePart.Reasoning("旧思考"),
        )

        val normalized = normalizeCotMessageParts(parts)

        assertEquals(2, normalized.size)
        assertTrue(normalized[0] is UIMessagePart.Reasoning)
        assertEquals("旧思考", (normalized[0] as UIMessagePart.Reasoning).reasoning)
        assertEquals("正文", (normalized[1] as UIMessagePart.Text).text)
    }

    @Test
    fun movesLegacyReasoningWhenTextHasNoCot() {
        val parts = listOf(
            UIMessagePart.Text("正文"),
            UIMessagePart.Reasoning("旧思考"),
        )

        val normalized = normalizeCotMessageParts(parts)

        assertTrue(normalized[0] is UIMessagePart.Reasoning)
        assertEquals("正文", (normalized[1] as UIMessagePart.Text).text)
    }
}
