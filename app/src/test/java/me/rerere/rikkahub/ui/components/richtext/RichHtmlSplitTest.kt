package me.rerere.rikkahub.ui.components.richtext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RichHtmlSplitTest {
    @Test
    fun splitsMarkdownHtmlAndMarkdown() {
        val text = """
            Intro

            <div style="display:block;margin:16px auto">Hello</div>

            Outro
        """.trimIndent()

        val segments = splitRichSegments(text)

        assertEquals(3, segments.size)
        assertEquals("Intro", segments[0].markdown)
        assertNull(segments[0].html)
        assertTrue(segments[1].html.orEmpty().contains("Hello"))
        assertNull(segments[1].markdown)
        assertEquals("Outro", segments[2].markdown)
    }

    @Test
    fun keepsNestedDivInOnePanel() {
        val text = "<div><div>inner</div><span>tail</span></div>"

        val segments = splitRichSegments(text)

        assertEquals(1, segments.size)
        assertNull(segments.single().markdown)
        assertEquals(text, segments.single().html?.trim())
    }

    @Test
    fun ignoresHtmlInsideFencedCode() {
        val text = """
            ```
            <div>not a panel</div>
            ```
        """.trimIndent()

        val segments = splitRichSegments(text)

        assertEquals(1, segments.size)
        assertNull(segments.single().html)
        assertTrue(segments.single().markdown.orEmpty().contains("<div>not a panel</div>"))
    }

    @Test
    fun keepsIncompletePanelAsMarkdown() {
        val text = "<div>unfinished"

        val segments = splitRichSegments(text)

        assertEquals(1, segments.size)
        assertNull(segments.single().html)
        assertEquals(text, segments.single().markdown)
    }

    @Test
    fun detectsPanel() {
        assertTrue(containsHtmlPanel("<div>panel</div>"))
        assertFalse(containsHtmlPanel("plain markdown"))
    }
}
