package me.rerere.document

import java.io.File
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser

/**
 * 极简 xlsx 读取: 只取前几张表的单元格文本, 用于应用内预览。
 * 不是完整实现 — 不计算公式、不处理合并单元格、不渲染样式。
 */
object XlsxParser {
    data class Sheet(
        val name: String,
        val rows: List<List<String>>,
        val truncated: Boolean,
    )

    fun parse(file: File, maxRows: Int = 300, maxSheets: Int = 3): List<Sheet> {
        ZipFile(file).use { zip ->
            zip.validateOfficeArchive()
            val sharedStrings = readSharedStrings(zip)
            val sheets = readSheetNames(zip)
            val result = mutableListOf<Sheet>()
            for ((index, name) in sheets.take(maxSheets).withIndex()) {
                val entry = zip.getEntry("xl/worksheets/sheet${index + 1}.xml") ?: continue
                val rows = zip.officeInput(entry).use { parseSheet(it, sharedStrings, maxRows) }
                result += Sheet(name = name, rows = rows.first, truncated = rows.second)
            }
            return result
        }
    }

    private fun readSharedStrings(zip: ZipFile): List<String> {
        val entry = zip.getEntry("xl/sharedStrings.xml") ?: return emptyList()
        val strings = mutableListOf<String>()
        zip.officeInput(entry).use { input ->
            val parser = newParser(input)
            var current: StringBuilder? = null
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                when (parser.eventType) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "si" -> current = StringBuilder()
                        "t" -> current?.append(parser.nextText())
                    }

                    XmlPullParser.END_TAG -> if (parser.name == "si") {
                        strings += current?.toString().orEmpty()
                        current = null
                    }
                }
                parser.next()
            }
        }
        return strings
    }

    private fun readSheetNames(zip: ZipFile): List<String> {
        val entry = zip.getEntry("xl/workbook.xml") ?: return listOf("Sheet1")
        val names = mutableListOf<String>()
        zip.officeInput(entry).use { input ->
            val parser = newParser(input)
            while (parser.eventType != XmlPullParser.END_DOCUMENT) {
                if (parser.eventType == XmlPullParser.START_TAG && parser.name == "sheet") {
                    parser.getAttributeValue(null, "name")?.let { names += it }
                }
                parser.next()
            }
        }
        return names.ifEmpty { listOf("Sheet1") }
    }

    private fun parseSheet(
        input: java.io.InputStream,
        sharedStrings: List<String>,
        maxRows: Int,
    ): Pair<List<List<String>>, Boolean> {
        val rows = mutableListOf<List<String>>()
        var truncated = false
        val parser = newParser(input)
        var rowIndex = 0
        var cells: MutableMap<Int, String>? = null
        var maxColumn = -1
        var cellRef: Int = -1
        var cellType: String? = null
        var value: StringBuilder? = null

        fun flushRow() {
            val current = cells ?: return
            if (current.isNotEmpty()) {
                val width = maxOf(current.keys.maxOrNull() ?: -1, maxColumn) + 1
                rows += List(width) { current[it].orEmpty() }
                maxColumn = maxOf(maxColumn, width - 1)
            }
            cells = null
            rowIndex++
        }

        while (parser.eventType != XmlPullParser.END_DOCUMENT) {
            when (parser.eventType) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "row" -> {
                        if (rowIndex >= maxRows) {
                            truncated = true
                            return rows to truncated
                        }
                        cells = mutableMapOf()
                    }

                    "c" -> {
                        cellRef = columnIndex(parser.getAttributeValue(null, "r").orEmpty())
                        cellType = parser.getAttributeValue(null, "t")
                        value = null
                    }

                    "v", "t" -> value = StringBuilder().append(parser.nextText())
                }

                XmlPullParser.END_TAG -> when (parser.name) {
                    "c" -> {
                        val raw = value?.toString()
                        if (!raw.isNullOrEmpty() && cellRef >= 0) {
                            cells?.put(cellRef, decode(raw, cellType, sharedStrings))
                        }
                        cellRef = -1
                        cellType = null
                        value = null
                    }

                    "row" -> flushRow()
                }
            }
            parser.next()
        }
        return rows to truncated
    }

    private fun decode(raw: String, type: String?, shared: List<String>): String = when (type) {
        "s" -> shared.getOrNull(raw.toIntOrNull() ?: -1).orEmpty()
        "b" -> if (raw == "1") "TRUE" else "FALSE"
        else -> raw
    }

    private fun columnIndex(ref: String): Int {
        var index = 0
        var seenLetter = false
        for (c in ref) {
            if (c in 'A'..'Z') {
                index = index * 26 + (c - 'A' + 1)
                seenLetter = true
            } else if (seenLetter) {
                break
            }
        }
        return if (seenLetter) index - 1 else -1
    }

    private fun newParser(input: java.io.InputStream): XmlPullParser = officeXmlParser(input)
}
