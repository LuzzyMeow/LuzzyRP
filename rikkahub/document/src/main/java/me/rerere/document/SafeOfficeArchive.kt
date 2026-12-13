package me.rerere.document

import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile
import org.kxml2.io.KXmlParser
import org.xmlpull.v1.XmlPullParser

internal const val MAX_OFFICE_ENTRIES = 4096
internal const val MAX_OFFICE_XML_BYTES = 64L * 1024 * 1024

internal fun ZipFile.validateOfficeArchive() {
    var count = 0
    entries().asSequence().forEach { entry ->
        if (++count > MAX_OFFICE_ENTRIES) throw IOException("Office 压缩包条目超过 $MAX_OFFICE_ENTRIES 个")
        if (entry.isOfficeXml && entry.size > MAX_OFFICE_XML_BYTES) {
            throw IOException("Office XML 条目超过解压大小上限")
        }
    }
}

internal fun ZipFile.officeInput(entry: java.util.zip.ZipEntry, limit: Long = MAX_OFFICE_XML_BYTES): InputStream {
    val raw = getInputStream(entry)
    return object : FilterInputStream(raw) {
        var total = 0L
        override fun read(): Int {
            val value = `in`.read()
            if (value >= 0 && ++total > limit) throw IOException("Office XML 条目超过解压大小上限")
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val count = `in`.read(buffer, offset, length)
            if (count > 0) {
                total += count
                if (total > limit) throw IOException("Office XML 条目超过解压大小上限")
            }
            return count
        }
    }
}

internal fun officeXmlParser(input: InputStream): XmlPullParser = KXmlParser().apply {
    setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
    try {
        setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
    } catch (_: Exception) {
        // KXmlParser does not resolve external entities even when this feature is unavailable.
    }
    setInput(input, "UTF-8")
}

private val java.util.zip.ZipEntry.isOfficeXml: Boolean
    get() = name == "word/document.xml" || name == "xl/workbook.xml" ||
        name == "xl/sharedStrings.xml" || name.startsWith("ppt/slides/") ||
        name.startsWith("ppt/notesSlides/") || name.startsWith("xl/worksheets/")
