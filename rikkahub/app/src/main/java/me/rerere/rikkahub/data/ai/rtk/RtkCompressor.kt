package me.rerere.rikkahub.data.ai.rtk

/**
 * Native Kotlin port of the generic rtk output chain.
 *
 * The upstream rtk engine is BUSL-1.1, so this deliberately implements only
 * format-agnostic text transforms and never copies rtk's rule code.
 */
data class RtkConfig(
    val minBytes: Int = 512,
    val maxBytes: Int = 24 * 1024,
    val stripAnsi: Boolean = true,
    val collapseProgress: Boolean = true,
    val dedupRepeated: Boolean = true,
    val elideBase64: Boolean = true,
    val capLines: Boolean = true,
    val excludeTools: Set<String> = setOf(
        "search_web",
        "workspace_read_file",
        "workspace_write_file",
        "workspace_edit_file",
        "show_image",
    ),
)

data class RtkReport(
    val beforeBytes: Int,
    val afterBytes: Int,
    val applied: List<String>,
) {
    val savedRatio: Double
        get() = if (beforeBytes == 0) 0.0 else 1.0 - afterBytes.toDouble() / beforeBytes
}

object RtkCompressor {
    private const val CAP_MAX_LINES = 300
    private const val CAP_HEAD_LINES = 50
    private const val CAP_TAIL_LINES = 200
    private const val BASE64_MIN_RUN = 512
    private const val CAP_MARKER_BUDGET = 64

    fun compress(
        tool: String,
        text: String,
        config: RtkConfig = RtkConfig(),
    ): Pair<String, RtkReport> {
        val before = text.length
        val report = RtkReport(beforeBytes = before, afterBytes = before, applied = emptyList())
        if (text.length <= config.minBytes || tool in config.excludeTools) {
            return text to report
        }
        var current = text
        val applied = mutableListOf<String>()

        if (config.stripAnsi) {
            val stripped = stripAnsi(current)
            if (stripped.length != current.length) {
                applied += "ansi"
                current = stripped
            }
        }
        if (config.collapseProgress) {
            val collapsed = collapseProgress(current)
            if (collapsed != current) {
                applied += "progress"
                current = collapsed
            }
        }
        if (config.dedupRepeated) {
            val deduped = dedupLines(current)
            if (deduped != current) {
                applied += "dedup"
                current = deduped
            }
        }
        if (config.elideBase64) {
            val elided = elideBase64(current)
            if (elided != current) {
                applied += "base64"
                current = elided
            }
        }
        if (config.capLines) {
            val capped = capLines(current)
            if (capped != current) {
                applied += "lines"
                current = capped
            }
        }
        if (utf8Length(current) > config.maxBytes) {
            current = capBytes(current, config.maxBytes)
            applied += "cap"
        }

        if (current.length >= text.length || estimateTokens(current) >= estimateTokens(text)) {
            return text to report
        }
        return current to RtkReport(beforeBytes = before, afterBytes = current.length, applied = applied)
    }

    /** ASCII ~4 chars/token, CJK/full-width ~0.6 token/char. */
    fun estimateTokens(text: String): Double {
        var tokens = 0.0
        var index = 0
        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            tokens += if (isCjk(codePoint)) 0.6 else 0.25
            index += Character.charCount(codePoint)
        }
        return tokens
    }

    fun stripAnsi(input: String): String {
        val out = StringBuilder(input.length)
        var index = 0
        while (index < input.length) {
            val ch = input[index]
            if (ch != '\u001B') {
                out.append(ch)
                index++
                continue
            }
            if (index + 1 >= input.length) break
            when (input[index + 1]) {
                '[' -> {
                    index += 2
                    while (index < input.length) {
                        val next = input[index]
                        index++
                        if (next in '@'..'~') break
                    }
                }
                ']' -> {
                    index += 2
                    while (index < input.length) {
                        val next = input[index]
                        index++
                        if (next == '\u0007') break
                        if (next == '\u001B' && index < input.length && input[index] == '\\') {
                            index++
                            break
                        }
                    }
                }
                else -> index += 2
            }
        }
        return out.toString()
    }

    fun collapseProgress(input: String): String {
        val out = StringBuilder(input.length)
        input.split('\n').forEachIndexed { index, line ->
            if (index > 0) out.append('\n')
            if ('\r' !in line) {
                out.append(line)
                return@forEachIndexed
            }
            val last = line.split('\r').lastOrNull { it.isNotBlank() } ?: ""
            out.append(last)
        }
        return out.toString()
    }

    fun dedupLines(input: String): String {
        val lines = input.split('\n')
        val out = ArrayList<String>(lines.size)
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            var end = index
            while (end + 1 < lines.size && lines[end + 1] == line) end++
            val run = end - index + 1
            if (run >= 3 && line.isNotBlank()) {
                out += "$line (×$run)"
            } else {
                repeat(run) { out += line }
            }
            index = end + 1
        }
        return out.joinToString("\n")
    }

    fun elideBase64(input: String): String {
        val out = StringBuilder(input.length)
        var index = 0
        while (index < input.length) {
            if (!isBase64Char(input[index])) {
                out.append(input[index])
                index++
                continue
            }
            var end = index
            while (end < input.length && isBase64Char(input[end])) end++
            val run = end - index
            if (run >= BASE64_MIN_RUN) {
                out.append("[base64 ").append(run).append(" chars]")
            } else {
                out.append(input, index, end)
            }
            index = end
        }
        return out.toString()
    }

    fun capLines(input: String): String {
        val lines = input.split('\n')
        if (lines.size <= CAP_MAX_LINES) return input
        val head = lines.take(CAP_HEAD_LINES)
        val tail = lines.takeLast(CAP_TAIL_LINES)
        val omitted = lines.size - head.size - tail.size
        return buildString(input.length) {
            append(head.joinToString("\n"))
            append("\n… [omitted ").append(omitted).append(" lines] …\n")
            append(tail.joinToString("\n"))
        }
    }

    fun capBytes(input: String, maxBytes: Int): String {
        val bytes = utf8Length(input)
        if (bytes <= maxBytes) return input
        if (input.length <= CAP_MARKER_BUDGET + 1) return input
        var charBudget = (input.length.toLong() * maxBytes / bytes).toInt()
            .coerceIn(CAP_MARKER_BUDGET + 1, input.length - 1)
        repeat(4) {
            val capped = capChars(input, charBudget)
            if (utf8Length(capped) <= maxBytes) return capped
            charBudget = (charBudget * 4 / 5).coerceAtLeast(CAP_MARKER_BUDGET + 1)
        }
        return capChars(
            input,
            ((maxBytes - CAP_MARKER_BUDGET) / 4).coerceAtLeast(CAP_MARKER_BUDGET + 1),
        )
    }

    private fun capChars(input: String, maxChars: Int): String {
        if (input.length <= maxChars) return input
        val bodyBudget = maxChars.saturatingSub(CAP_MARKER_BUDGET)
        val headBudget = bodyBudget / 2
        val tailBudget = bodyBudget - headBudget
        val headEnd = floorBoundary(input, headBudget)
        val tailStart = ceilBoundary(input, input.length - tailBudget)
        return buildString(maxChars + CAP_MARKER_BUDGET) {
            append(input, 0, headEnd)
            append("\n… [omitted ").append(tailStart - headEnd).append(" chars] …\n")
            append(input, tailStart, input.length)
        }
    }

    private fun utf8Length(text: String): Int {
        var total = 0
        var index = 0
        while (index < text.length) {
            val codePoint = Character.codePointAt(text, index)
            total += when {
                codePoint < 0x80 -> 1
                codePoint < 0x800 -> 2
                codePoint < 0x10000 -> 3
                else -> 4
            }
            index += Character.charCount(codePoint)
        }
        return total
    }

    private fun Int.saturatingSub(other: Int): Int = (this - other).coerceAtLeast(0)

    private fun floorBoundary(text: String, index: Int): Int {
        var value = index.coerceIn(0, text.length)
        if (value > 0 && value < text.length &&
            text[value - 1].isHighSurrogate() && text[value].isLowSurrogate()
        ) {
            value--
        }
        return value
    }

    private fun ceilBoundary(text: String, index: Int): Int {
        var value = index.coerceIn(0, text.length)
        if (value > 0 && value < text.length &&
            text[value - 1].isHighSurrogate() && text[value].isLowSurrogate()
        ) {
            value++
        }
        return value
    }

    private fun isBase64Char(ch: Char): Boolean =
        ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch == '+' || ch == '/' || ch == '='

    private fun isCjk(codePoint: Int): Boolean =
        codePoint in 0x2E80..0x9FFF ||
            codePoint in 0xF900..0xFAFF ||
            codePoint in 0xFF00..0xFFEF ||
            codePoint in 0x3000..0x303F ||
            codePoint in 0xAC00..0xD7AF ||
            codePoint in 0x3040..0x30FF
}
