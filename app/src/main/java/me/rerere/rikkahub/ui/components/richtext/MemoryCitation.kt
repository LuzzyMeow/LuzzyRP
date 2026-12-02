package me.rerere.rikkahub.ui.components.richtext

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode

internal const val MEMORY_CITATION_DESTINATION_PREFIX = "luzzy-memory:"

private val MEMORY_CITATION_GROUP = Regex("""(?:[\[［]M\d{1,6}[\]］])+""")
private val MEMORY_CITATION_NUMBER = Regex("""M(\d{1,6})""")

internal fun decorateMemoryCitationsForMarkdown(
    content: String,
    labels: Map<Int, String>,
): String {
    if (!content.contains("[M") && !content.contains("［M")) return content
    val output = StringBuilder(content.length + 32)
    var index = 0
    var fence: String? = null
    while (index < content.length) {
        val atLineStart = index == 0 || content[index - 1] == '\n'
        if (atLineStart) {
            val lineEnd = content.indexOf('\n', index).let { if (it < 0) content.length else it }
            val line = content.substring(index, lineEnd)
            val trimmed = line.trimStart()
            val activeFence = fence
            if (activeFence != null) {
                output.append(line)
                index = lineEnd
                if (trimmed.startsWith(activeFence)) fence = null
                if (index < content.length) output.append('\n')
                index = (index + 1).coerceAtMost(content.length)
                continue
            }
            val marker = when {
                trimmed.startsWith("```") -> "```"
                trimmed.startsWith("~~~") -> "~~~"
                else -> null
            }
            if (marker != null) {
                fence = marker
                output.append(line)
                index = lineEnd
                if (index < content.length) output.append('\n')
                index = (index + 1).coerceAtMost(content.length)
                continue
            }
        }

        if (content[index] == '`') {
            val runLength = content.countRun(index, '`')
            val delimiter = "`".repeat(runLength)
            val close = content.indexOf(delimiter, index + runLength)
            val end = if (close < 0) content.length else close + runLength
            output.append(content, index, end)
            index = end
            continue
        }

        if (content[index] == '\\' &&
            index + 1 < content.length &&
            (content[index + 1] == '[' || content[index + 1] == '［')
        ) {
            output.append(content[index]).append(content[index + 1])
            index += 2
            continue
        }

        val match = MEMORY_CITATION_GROUP.find(content, index)
        if (match?.range?.first == index) {
            MEMORY_CITATION_NUMBER.findAll(match.value).forEach { citation ->
                val number = citation.groupValues[1].toInt()
                val label = labels[number] ?: "?"
                output.append('[').append(label).append("](")
                    .append(MEMORY_CITATION_DESTINATION_PREFIX).append(number).append(')')
            }
            index = match.range.last + 1
            continue
        }
        if (match != null) {
            val nextSpecial = listOf(
                content.indexOf('`', index),
                content.indexOf('\\', index),
                content.indexOf('\n', index),
            ).filter { it in index until match.range.first }.minOrNull()
            if (nextSpecial == null) {
                output.append(content, index, match.range.first)
                index = match.range.first
                continue
            }
        }

        output.append(content[index])
        index++
    }
    return output.toString()
}

internal fun memoryCitationNumbersFromDestination(destination: String): List<Int>? {
    if (!destination.startsWith(MEMORY_CITATION_DESTINATION_PREFIX)) return null
    val value = destination.removePrefix(MEMORY_CITATION_DESTINATION_PREFIX)
    return value.split(',').mapNotNull { it.toIntOrNull() }.distinct().takeIf { it.isNotEmpty() }
}

internal fun decorateMemoryCitationsInHtml(
    html: String,
    labels: Map<Int, String>,
): String {
    if (!html.contains("[M") && !html.contains("［M")) return html
    val document = Jsoup.parseBodyFragment(html)
    val textNodes = mutableListOf<TextNode>()
    document.body().traverse(object : org.jsoup.select.NodeVisitor {
        override fun head(node: org.jsoup.nodes.Node, depth: Int) {
            if (node !is TextNode) return
            if (node.parent()?.closest("pre, code, a, button, script, style, textarea") != null) return
            if (MEMORY_CITATION_GROUP.containsMatchIn(node.text())) textNodes += node
        }

        override fun tail(node: org.jsoup.nodes.Node, depth: Int) {}
    })
    textNodes.forEach { original ->
        val text = original.text()
        val matches = MEMORY_CITATION_GROUP.findAll(text).toList()
        if (matches.isEmpty()) return@forEach
        var cursor = 0
        matches.forEach { match ->
            if (match.range.first > cursor) {
                original.before(TextNode(text.substring(cursor, match.range.first)))
            }
            val numbers = MEMORY_CITATION_NUMBER.findAll(match.value)
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .distinct()
                .toList()
            val span = Element("span")
                .addClass("luzzy-memory-cite")
                .attr("data-memory-nos", numbers.joinToString(","))
                .text(numbers.joinToString(",") { labels[it] ?: "?" })
            original.before(span)
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            original.before(TextNode(text.substring(cursor)))
        }
        original.remove()
    }
    return document.body().html()
}

private fun String.countRun(start: Int, char: Char): Int {
    var index = start
    while (index < length && this[index] == char) index++
    return index - start
}
