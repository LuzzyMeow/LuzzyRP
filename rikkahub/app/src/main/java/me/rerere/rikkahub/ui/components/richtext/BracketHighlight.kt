package me.rerere.rikkahub.ui.components.richtext

import androidx.compose.ui.graphics.Color
import kotlin.math.roundToInt

internal val BRACKET_ORANGE = Color(0xFFF59E0B)
private val BRACKET_PAIRS = listOf(
    '"' to '"',
    '“' to '”',
    '「' to '」',
    '『' to '』',
    '【' to '】',
    '（' to '）',
    '[' to ']',
    '<' to '>',
    '《' to '》',
)

/** 只用用户手动选的颜色，未选时用默认橙；不做任何自动换色 */
internal fun resolveBracketHighlightColor(custom: Color?): Color = custom ?: BRACKET_ORANGE

internal fun highlightBracketPairs(content: String, color: Color): String {
    if (content.isEmpty()) return content
    val style = "color:${color.toCssHex()}"
    val result = StringBuilder(content.length + 32)
    var index = 0

    while (index < content.length) {
        if (content.startsWith("```", index) || content.startsWith("~~~", index)) {
            val marker = content.substring(index, index + 3)
            val close = content.indexOf(marker, index + 3)
            val end = if (close == -1) content.length else close + 3
            result.append(content, index, end)
            index = end
            continue
        }

        if (content[index] == '`') {
            val close = content.indexOf('`', index + 1)
            val end = if (close == -1) content.length else close + 1
            result.append(content, index, end)
            index = end
            continue
        }

        if (content[index] == '<') {
            val tagEnd = content.indexOf('>', index + 1)
            if (tagEnd != -1 && isHtmlTagLike(content, index, tagEnd)) {
                result.append(content, index, tagEnd + 1)
                index = tagEnd + 1
                continue
            }
        }

        val pair = BRACKET_PAIRS.firstOrNull { it.first == content[index] }
        if (pair != null) {
            val close = content.indexOf(pair.second, index + 1)
            if (close != -1 && canHighlight(content, index, close, pair.first)) {
                result.append("<span style=\"$style\">")
                result.append(content, index, close + 1)
                result.append("</span>")
                index = close + 1
                continue
            }
        }

        result.append(content[index])
        index++
    }

    return result.toString()
}

private fun canHighlight(
    content: String,
    start: Int,
    end: Int,
    opener: Char,
): Boolean {
    if (end <= start + 1) return false
    val inner = content.substring(start + 1, end)
    if (inner.contains('\n') || inner.contains('\r')) return false
    if (inner.any { it == '`' || it == '*' || it == '_' || it == '~' }) return false
    if (inner.contains('<') || inner.contains('>')) return false

    if (opener == '[') {
        if (start > 0 && content[start - 1] == '!') return false
        if (end + 1 < content.length && content[end + 1] == '(') return false
    }

    if (opener == '<' && inner.contains("://")) return false
    return true
}

private fun isHtmlTagLike(content: String, start: Int, end: Int): Boolean {
    val first = content.getOrNull(start + 1) ?: return false
    if (!first.isLetter() && first != '/' && first != '!' && first != '?') return false
    return content.substring(start + 1, end).isNotBlank()
}

private fun Color.toCssHex(): String {
    val red = (red * 255f).roundToInt().coerceIn(0, 255)
    val green = (green * 255f).roundToInt().coerceIn(0, 255)
    val blue = (blue * 255f).roundToInt().coerceIn(0, 255)
    return "#%02X%02X%02X".format(red, green, blue)
}

