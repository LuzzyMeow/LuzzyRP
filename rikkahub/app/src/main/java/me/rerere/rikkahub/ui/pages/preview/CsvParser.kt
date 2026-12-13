package me.rerere.rikkahub.ui.pages.preview

import java.io.Reader

data class CsvTable(
    val rows: List<List<String>>,
    val truncated: Boolean,
)

object CsvParser {
    fun parse(reader: Reader, delimiter: Char = ',', maxRows: Int = 1000, maxColumns: Int = 100): CsvTable {
        require(maxRows >= 0 && maxColumns > 0)
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var afterQuote = false
        var rowStarted = false
        var skipLf = false
        var truncated = false
        var read = 0

        fun endCell() {
            if (row.size < maxColumns) row += cell.toString()
            else truncated = true
            cell.setLength(0)
            afterQuote = false
        }

        fun endRow() {
            endCell()
            if (rowStarted && row.any { it.isNotEmpty() }) {
                if (rows.size < maxRows) rows += row.toList()
                else truncated = true
            }
            row.clear()
            rowStarted = false
        }

        reader.use { input ->
            while (true) {
                val next = input.read()
                if (next < 0) break
                if (++read > MAX_CHARS) { truncated = true; break }
                val c = next.toChar()
                if (quoted) {
                    if (c == '"') {
                        if (afterQuote) {
                            cell.append('"')
                            afterQuote = false
                        } else {
                            quoted = false
                            afterQuote = true
                        }
                    } else {
                        cell.append(c)
                    }
                    continue
                }
                if (skipLf) {
                    skipLf = false
                    if (c == '\n') continue
                }
                if (afterQuote) {
                    if (c == '"') {
                        cell.append('"')
                        quoted = true
                        afterQuote = false
                        continue
                    }
                    afterQuote = false
                }
                rowStarted = true
                when (c) {
                    '"' -> if (afterQuote) {
                        cell.append('"')
                    } else if (cell.isEmpty()) {
                        quoted = true
                    }

                    delimiter -> endCell()
                    '\n' -> endRow()
                    '\r' -> { endRow(); skipLf = true }
                    else -> cell.append(c)
                }
            }
        }
        if (quoted) truncated = true
        if (rowStarted) endRow()
        return CsvTable(rows, truncated)
    }

    private const val MAX_CHARS = 4 * 1024 * 1024
}
