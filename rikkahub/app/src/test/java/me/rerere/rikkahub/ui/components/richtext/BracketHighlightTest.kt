package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Test

class BracketHighlightTest {
    @Test
    fun wrapsSupportedBracketPairsInColorSpan() {
        assertEquals(
            "<span style=\"color:#FF0000\">【测试】</span>",
            highlightBracketPairs("【测试】", Color.Red),
        )
    }

    @Test
    fun leavesCodeAndMarkdownLinksUntouched() {
        assertEquals(
            "`【代码】`",
            highlightBracketPairs("`【代码】`", Color.Red),
        )
        assertEquals(
            "[链接](https://example.com)",
            highlightBracketPairs("[链接](https://example.com)", Color.Red),
        )
        assertEquals(
            "```\n【代码】\n```",
            highlightBracketPairs("```\n【代码】\n```", Color.Red),
        )
    }

    @Test
    fun keepsTheColorTheUserPicked() {
        assertEquals(Color(0xFF3B82F6), resolveBracketHighlightColor(Color(0xFF3B82F6)))
        assertEquals(BRACKET_ORANGE, resolveBracketHighlightColor(null))
    }
}
