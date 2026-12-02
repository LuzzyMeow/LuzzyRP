package me.rerere.rikkahub.ui.components.richtext

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryCitationTest {
    @Test
    fun markdownCitationsBecomeClickableMemoryLinks() {
        val decorated = decorateMemoryCitationsForMarkdown(
            "她兑现了约定。[M12]",
            mapOf(12 to "12"),
        )

        assertEquals("她兑现了约定。[12](luzzy-memory:12)", decorated)
    }

    @Test
    fun adjacentAndFullWidthCitationsKeepTheirLabels() {
        val decorated = decorateMemoryCitationsForMarkdown(
            "两件事同时发生。[M3][M9] 旧事也有关［M12］",
            mapOf(3 to "3", 9 to "1-5", 12 to "12"),
        )

        assertEquals(
            "两件事同时发生。[3](luzzy-memory:3)[1-5](luzzy-memory:9) 旧事也有关[12](luzzy-memory:12)",
            decorated,
        )
    }

    @Test
    fun codeSpansAndFencesAreNotRewritten() {
        val source = """
            `[M1]` and ```[M2]```
            ```
            [M3]
            ```
            [M4]
        """.trimIndent()

        val decorated = decorateMemoryCitationsForMarkdown(source, mapOf(4 to "4"))

        assertTrue(decorated.contains("`[M1]`"))
        assertTrue("actual=$decorated", decorated.contains("```[M2]```"))
        assertTrue(decorated.contains("```\n[M3]\n```"))
        assertTrue(decorated.endsWith("[4](luzzy-memory:4)"))
    }

    @Test
    fun escapedCitationStaysLiteral() {
        val decorated = decorateMemoryCitationsForMarkdown(
            "\\[M1] and [M2]",
            mapOf(2 to "2"),
        )

        assertEquals("\\[M1] and [2](luzzy-memory:2)", decorated)
    }

    @Test
    fun memoryDestinationsAreParsed() {
        assertEquals(listOf(3, 12), memoryCitationNumbersFromDestination("luzzy-memory:3,12,12"))
        assertEquals(null, memoryCitationNumbersFromDestination("https://example.com"))
    }

    @Test
    fun htmlCitationsBecomeSpansAndSkipCode() {
        val decorated = decorateMemoryCitationsInHtml(
            "<p>前文[M3][M12]</p><pre>[M1]</pre><p>[M2]</p>",
            mapOf(2 to "2", 3 to "3", 12 to "1-5"),
        )

        assertTrue(decorated.contains("data-memory-nos=\"3,12\""))
        assertTrue(decorated.contains(">3,1-5</span>"))
        assertTrue(decorated.contains("<pre>[M1]</pre>"))
        assertTrue(decorated.contains("data-memory-nos=\"2\""))
        assertFalse(decorated.contains(">12</span>"))
    }
}
