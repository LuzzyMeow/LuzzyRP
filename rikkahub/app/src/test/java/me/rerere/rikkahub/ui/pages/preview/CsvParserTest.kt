package me.rerere.rikkahub.ui.pages.preview

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvParserTest {
    @Test
    fun parsesQuotesEscapesAndMultilineCells() {
        val result = CsvParser.parse("a,b,c\n\"one, two\",\"say \"\"hi\"\"\",\"line1\nline2\"\n".reader())
        assertEquals(listOf(listOf("a", "b", "c"), listOf("one, two", "say \"hi\"", "line1\nline2")), result.rows)
        assertTrue(!result.truncated)
    }

    @Test
    fun parsesTsvAndPreservesEmptyCells() {
        val result = CsvParser.parse("\t\r\n\tx\t\r\n".reader(), '\t')
        assertEquals(listOf(listOf("", "x", "")), result.rows)
    }

    @Test
    fun defaultsToThousandRowsAndHandlesCrlfOutsideQuotes() {
        val input = buildString {
            append("a,b\r\n\"\"\"quoted\"\"\",value\r\n")
            repeat(1000) { append("$it,x\r\n") }
        }
        val result = CsvParser.parse(input.reader())
        assertEquals(1000, result.rows.size)
        assertEquals(listOf("\"quoted\"", "value"), result.rows[1])
        assertTrue(result.truncated)
    }

    @Test
    fun reportsColumnTruncationAndUnterminatedQuotes() {
        val columns = CsvParser.parse("a,b,c\n".reader(), maxColumns = 2)
        assertEquals(listOf(listOf("a", "b")), columns.rows)
        assertTrue(columns.truncated)
        assertTrue(CsvParser.parse("\"unterminated".reader()).truncated)
    }

    @Test
    fun enforcesRowLimit() {
        val result = CsvParser.parse("1\n2\n3\n".reader(), maxRows = 2)
        assertEquals(2, result.rows.size)
        assertTrue(result.truncated)
    }
}
