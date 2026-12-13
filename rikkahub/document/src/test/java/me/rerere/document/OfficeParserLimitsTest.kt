package me.rerere.document

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OfficeParserLimitsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun rejectsArchivesWithTooManyEntriesBeforeParsing() {
        val file = folder.newFile("many.zip")
        ZipOutputStream(file.outputStream()).use { zip ->
            repeat(MAX_OFFICE_ENTRIES + 1) { index ->
                zip.putNextEntry(ZipEntry("unused/$index.xml"))
                zip.write(0)
                zip.closeEntry()
            }
        }
        assertTrue(DocxParser.parse(file).contains("4096"))
        assertTrue(PptxParser.parse(file).contains("4096"))
        val error = assertThrows(Exception::class.java) { XlsxParser.parse(file) }
        assertTrue(error.message.orEmpty().contains("4096"))
    }

    @Test
    fun countsActualEntryBytesInsteadOfTrustingZipMetadata() {
        val file = zip("word/document.xml" to "123456789")
        java.util.zip.ZipFile(file).use { zip ->
            val error = assertThrows(java.io.IOException::class.java) {
                zip.officeInput(zip.getEntry("word/document.xml"), limit = 4).use { it.readBytes() }
            }
            assertTrue(error.message.orEmpty().contains("上限"))
        }
    }

    @Test
    fun docxAndPptxStillReadNormalDocuments() {
        val docx = zip(
            "word/document.xml" to """<w:document xmlns:w="urn:w"><w:body><w:p><w:r><w:t>Hello</w:t></w:r></w:p></w:body></w:document>""",
        )
        assertTrue(DocxParser.parse(docx).contains("Hello"))
        val pptx = zip(
            "ppt/slides/slide1.xml" to """<p:sld xmlns:p="urn:p" xmlns:a="urn:a"><p:sp><p:txBody><a:p><a:r><a:t>Slide text</a:t></a:r></a:p></p:txBody></p:sp></p:sld>""",
        )
        val text = PptxParser.parse(pptx)
        assertTrue(text.contains("## Slide 1"))
        assertTrue(text.contains("Slide text"))
    }

    @Test
    fun xmlDoctypeCannotInjectExternalText() {
        val secret = "EXTERNAL_SECRET_MUST_NOT_APPEAR"
        val xml = """<!DOCTYPE w:document [<!ENTITY xxe SYSTEM "file:///definitely-not-readable/$secret">]><w:document xmlns:w="urn:w"><w:body><w:p><w:r><w:t>&xxe;</w:t></w:r></w:p></w:body></w:document>"""
        val result = DocxParser.parse(zip("word/document.xml" to xml))
        assertFalse(result.contains(secret))
    }

    @Test
    fun xlsxTruncatesAtRequestedRowLimit() {
        val rows = (1..3).joinToString("") { """<row><c r="A$it"><v>$it</v></c></row>""" }
        val sheet = XlsxParser.parse(zip("xl/worksheets/sheet1.xml" to "<worksheet><sheetData>$rows</sheetData></worksheet>"), maxRows = 2).single()
        assertEquals(2, sheet.rows.size)
        assertTrue(sheet.truncated)
    }

    private fun zip(vararg entries: Pair<String, String>): File {
        val file = folder.newFile()
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return file
    }
}
