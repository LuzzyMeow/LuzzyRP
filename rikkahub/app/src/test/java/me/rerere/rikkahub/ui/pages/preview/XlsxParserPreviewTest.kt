package me.rerere.rikkahub.ui.pages.preview

import me.rerere.document.XlsxParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class XlsxParserPreviewTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun readsSharedInlineAndSparseCellsWithColumnIndexes() {
        val file = workbook(
            """
            <workbook><sheets><sheet name="Data"/></sheets></workbook>
            """.trimIndent(),
            """
            <sst><si><t>Shared</t></si></sst>
            """.trimIndent(),
            """
            <worksheet><sheetData>
            <row r="1"><c r="A1" t="s"><v>0</v></c><c r="C1" t="inlineStr"><is><t>Inline</t></is></c><c r="E1"><v>42</v></c></row>
            <row r="2"><c r="B2" t="inlineStr"><is><t>Second</t></is></c><c r="D2"/></row>
            </sheetData></worksheet>
            """.trimIndent(),
        )
        val sheet = XlsxParser.parse(file, maxSheets = 3).single()
        assertEquals("Data", sheet.name)
        assertEquals(listOf("Shared", "", "Inline", "", "42"), sheet.rows[0])
        assertEquals(listOf("", "Second", "", "", ""), sheet.rows[1])
        assertFalse(sheet.truncated)
    }

    @Test
    fun limitsSheetsAndRows() {
        val file = workbook(
            "<workbook><sheets><sheet name=\"One\"/><sheet name=\"Two\"/><sheet name=\"Three\"/><sheet name=\"Four\"/></sheets></workbook>",
            null,
            "<worksheet><sheetData><row><c r=\"A1\"><v>1</v></c></row><row><c r=\"A2\"><v>2</v></c></row></sheetData></worksheet>",
        )
        val sheets = XlsxParser.parse(file, maxRows = 1, maxSheets = 3)
        assertEquals(listOf("One", "Two", "Three"), sheets.map { it.name })
        assertTrue(sheets.all { it.truncated })
    }

    private fun workbook(workbookXml: String, sharedXml: String?, sheetXml: String): File {
        val file = folder.newFile("preview.xlsx")
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.put("xl/workbook.xml", workbookXml)
            if (sharedXml != null) zip.put("xl/sharedStrings.xml", sharedXml)
            zip.put("xl/worksheets/sheet1.xml", sheetXml)
            zip.put("xl/worksheets/sheet2.xml", sheetXml)
            zip.put("xl/worksheets/sheet3.xml", sheetXml)
            zip.put("xl/worksheets/sheet4.xml", sheetXml)
        }
        return file
    }

    private fun ZipOutputStream.put(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray())
        closeEntry()
    }
}
