package me.rerere.rikkahub.utils

internal data class CotSplitResult(
    val main: String,
    val cot: String,
)

internal fun splitCotText(text: String): CotSplitResult {
    if (text.isBlank()) return CotSplitResult("", "")
    val blocks = mutableListOf<String>()
    var main = COT_BLOCK.replace(text) { match ->
        blocks += match.groupValues[2]
        ""
    }
    COT_OPEN.find(main)?.let { open ->
        blocks += main.substring(open.range.last + 1)
        main = main.substring(0, open.range.first)
    }
    return CotSplitResult(
        main = main.trim(),
        cot = blocks.map { it.trim() }.filter { it.isNotBlank() }.joinToString("\n\n"),
    )
}

private val COT_BLOCK = Regex(
    """<\s*(cot|thinking|think)\b[^>]*>([\s\S]*?)<\s*/\s*\1\s*>""",
    RegexOption.IGNORE_CASE,
)
private val COT_OPEN = Regex(
    """<\s*(cot|thinking|think)\b[^>]*>""",
    RegexOption.IGNORE_CASE,
)
