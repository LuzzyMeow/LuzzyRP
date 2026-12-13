package me.rerere.rikkahub.data.ai.uiscript

/**
 * RisuAI 的模板宏子集：{{getvar::}}、{{equal::}}、{{not_equal::}}、{{? }}、{{#when::}}…{{/when}}、
 * {{screen_width}}、{{chat_index}}、{{lastmessageid}}。CharX 卡的首条消息与背景脚本大量依赖它们，
 * 不展开会把宏原样显示出来。
 */
object RisuMacros {
    fun expand(
        text: String,
        vars: Map<String, String>,
        screenWidth: Int,
        chatIndex: Int = -1,
        lastMessageId: Int = -1,
    ): String {
        if (!text.contains("{{")) return text
        @Suppress("UNCHECKED_CAST")
        val sink = vars as? MutableMap<String, String> ?: LinkedHashMap(vars)
        val context = MacroContext(sink, screenWidth, chatIndex, lastMessageId)
        return runCatching { render(text, context, 0) }.getOrDefault(text)
    }

    private class MacroContext(
        val vars: MutableMap<String, String>,
        val width: Int,
        val chatIndex: Int,
        val lastMessageId: Int,
    ) {
        // 调用方可能传入只读 map，写入失败只丢变量，不能连累整段宏展开
        fun setVar(name: String, value: String) {
            runCatching { vars[name] = value }
        }
    }

    private fun render(text: String, ctx: MacroContext, depth: Int): String {
        if (depth >= MAX_RENDER_DEPTH) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val open = text.indexOf("{{", i)
            if (open < 0) {
                out.append(text, i, text.length)
                break
            }
            out.append(text, i, open)
            val close = matchBraces(text, open)
            if (close < 0) {
                out.append(text, open, text.length)
                break
            }
            val body = text.substring(open + 2, close - 2)
            val head = body.trim()
            if (head.startsWith("#when::")) {
                val end = findBlockEnd(text, close)
                if (end == null) {
                    out.append(text, open, close)
                    i = close
                    continue
                }
                if (whenCondition(head, ctx, depth)) {
                    out.append(render(text.substring(close, end.first), ctx, depth + 1))
                }
                i = end.second
            } else {
                out.append(directive(body, ctx, depth))
                i = close
            }
        }
        return out.toString()
    }

    private fun directive(body: String, ctx: MacroContext, depth: Int): String {
        val trimmed = body.trim()
        return when {
            trimmed == "screen_width" -> ctx.width.toString()
            trimmed == "chat_index" -> ctx.chatIndex.toString()
            trimmed == "lastmessageid" -> ctx.lastMessageId.toString()
            trimmed.startsWith("getvar::") -> {
                val name = splitTop(trimmed, 2).getOrNull(1).orEmpty().trim()
                ctx.vars[name].orEmpty()
            }
            trimmed.startsWith("equal::") -> {
                val parts = splitTop(trimmed, 3)
                val left = render(parts.getOrNull(1).orEmpty(), ctx, depth + 1)
                val right = render(parts.getOrNull(2).orEmpty(), ctx, depth + 1)
                if (left == right) "1" else ""
            }
            trimmed.startsWith("not_equal::") -> {
                val parts = splitTop(trimmed, 3)
                val left = render(parts.getOrNull(1).orEmpty(), ctx, depth + 1)
                val right = render(parts.getOrNull(2).orEmpty(), ctx, depth + 1)
                if (left != right) "1" else ""
            }
            trimmed.startsWith("?") -> {
                val expression = render(trimmed.removePrefix("?").trim(), ctx, depth + 1)
                // {{? }} 在卡片里既当条件用也当算式用（如 {{? {{lastmessageid}}-16}}），
                // 纯算式要返回结果本身，返回 1/空 会让外层的比较拿到错误的值
                arithmetic(expression) ?: if (evaluate(expression)) "1" else ""
            }
            trimmed.startsWith("greater_equal::") -> compareDirective(trimmed, ctx, depth) { l, r -> l >= r }
            trimmed.startsWith("greater_than::") -> compareDirective(trimmed, ctx, depth) { l, r -> l > r }
            trimmed.startsWith("less_equal::") -> compareDirective(trimmed, ctx, depth) { l, r -> l <= r }
            trimmed.startsWith("less_than::") -> compareDirective(trimmed, ctx, depth) { l, r -> l < r }
            trimmed.startsWith("setvar::") -> {
                val parts = splitTop(trimmed, 3)
                val name = parts.getOrNull(1).orEmpty().trim()
                if (name.isEmpty()) {
                    ""
                } else {
                    ctx.setVar(name, render(parts.getOrNull(2).orEmpty(), ctx, depth + 1))
                    ""
                }
            }
            trimmed.startsWith("addvar::") -> {
                val parts = splitTop(trimmed, 3)
                val name = parts.getOrNull(1).orEmpty().trim()
                if (name.isEmpty()) {
                    ""
                } else {
                    val added = render(parts.getOrNull(2).orEmpty(), ctx, depth + 1)
                    ctx.setVar(name, ctx.vars[name].orEmpty() + added)
                    ""
                }
            }
            // 未实现的指令保留原文，清空会吃掉 RP 模板里的变量写入
            else -> "{{" + body + "}}"
        }
    }

    /** {{#when::字段::op::值}} 按字段比较；{{#when::legacy::cond}} 的模式关键字可省略，取最后一段当条件。 */
    private fun whenCondition(head: String, ctx: MacroContext, depth: Int): Boolean {
        val parts = splitTop(head.removePrefix("#when::"), Int.MAX_VALUE)
        if (parts.size >= 3 && parts[1].trim() in COMPARISONS) {
            val left = fieldValue(parts[0], ctx, depth).trim()
            val right = render(parts.drop(2).joinToString("::"), ctx, depth + 1).trim()
            return compare(parts[1].trim(), left, right)
        }
        val cond = parts.lastOrNull().orEmpty()
        return isTruthy(render(cond, ctx, depth + 1))
    }

    private fun fieldValue(field: String, ctx: MacroContext, depth: Int): String {
        val trimmed = field.trim()
        return when {
            trimmed == "screen_width" -> ctx.width.toString()
            trimmed == "chat_index" -> ctx.chatIndex.toString()
            trimmed == "lastmessageid" -> ctx.lastMessageId.toString()
            trimmed.contains("{{") -> render(trimmed, ctx, depth + 1)
            else -> ctx.vars[trimmed].orEmpty()
        }
    }

    /** 支持 || && ! 括号与数值/字符串比较，其余按非空判真。 */
    private fun evaluate(expression: String): Boolean {
        var text = expression.trim()
        while (text.length >= 2 && text.startsWith("(") && text.endsWith(")") && wrapsWhole(text)) {
            text = text.substring(1, text.length - 1).trim()
        }
        if (text.isEmpty()) return false
        splitTopLevel(text, "||")?.let { parts -> return parts.any(::evaluate) }
        splitTopLevel(text, "&&")?.let { parts -> return parts.all(::evaluate) }
        if (text.startsWith("!")) return !evaluate(text.substring(1))
        for (operator in COMPARISONS) {
            splitTopLevel(text, operator)?.let { parts ->
                if (parts.size != 2) return false
                return compare(operator, parts[0].trim(), parts[1].trim())
            }
        }
        return isTruthy(text)
    }

    /** {{greater_equal::a::b}} 这类直接返回 "1"/""，供 {{#when::}} 判真。 */
    private fun compareDirective(
        body: String,
        ctx: MacroContext,
        depth: Int,
        op: (Double, Double) -> Boolean,
    ): String {
        val parts = splitTop(body, 3)
        val left = render(parts.getOrNull(1).orEmpty(), ctx, depth + 1).trim()
        val right = render(parts.getOrNull(2).orEmpty(), ctx, depth + 1).trim()
        val l = left.toDoubleOrNull() ?: return ""
        val r = right.toDoubleOrNull() ?: return ""
        return if (op(l, r)) "1" else ""
    }

    /**
     * 纯算式的 {{? }} 直接求值返回结果，非算式返回 null。
     *
     * 卡片里 {{? {{lastmessageid}}-16}} 只当减法用，结果再喂给 {{greater_equal::}}；
     * 按布尔判真返回 "1" 会让所有历史消息都通过判断。
     */
    private fun arithmetic(expression: String): String? {
        val text = expression.trim()
        if (text.isEmpty()) return null
        if (!text.any { it.isDigit() }) return null
        if (text.any { it.isLetter() || it == '_' }) return null
        // 单个数字要按判真处理（{{? 0}} 表示否），只有真正含运算符的才算算式
        if (text.drop(1).none { it == '+' || it == '-' || it == '*' || it == '/' || it == '(' }) return null
        val value = evaluateArithmetic(text) ?: return null
        return if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
    }

    // 只处理 + - * / 与括号的整数/小数四则运算，遇到别的字符直接放弃
    private fun evaluateArithmetic(text: String): Double? = ArithmeticParser(text).parse()

    private class ArithmeticParser(private val text: String) {
        private var index = 0

        fun parse(): Double? {
            val value = parseExpr() ?: return null
            skipSpaces()
            return if (index == text.length) value else null
        }

        private fun skipSpaces() {
            while (index < text.length && text[index] == ' ') index++
        }

        private fun parseExpr(): Double? {
            var value = parseTerm() ?: return null
            while (true) {
                skipSpaces()
                if (index >= text.length) return value
                when (text[index]) {
                    '+' -> { index++; value += parseTerm() ?: return null }
                    '-' -> { index++; value -= parseTerm() ?: return null }
                    else -> return value
                }
            }
        }

        private fun parseTerm(): Double? {
            var value = parseFactor() ?: return null
            while (true) {
                skipSpaces()
                if (index >= text.length) return value
                when (text[index]) {
                    '*' -> { index++; value *= parseFactor() ?: return null }
                    '/' -> {
                        index++
                        val divisor = parseFactor() ?: return null
                        if (divisor == 0.0) return null
                        value /= divisor
                    }
                    else -> return value
                }
            }
        }

        private fun parseFactor(): Double? {
            skipSpaces()
            if (index >= text.length) return null
            if (text[index] == '(') {
                index++
                val inner = parseExpr() ?: return null
                skipSpaces()
                if (index >= text.length || text[index] != ')') return null
                index++
                return inner
            }
            if (text[index] == '-') {
                index++
                return parseFactor()?.let { -it }
            }
            val start = index
            while (index < text.length && (text[index].isDigit() || text[index] == '.')) index++
            if (start == index) return null
            return text.substring(start, index).toDoubleOrNull()
        }
    }

    private fun compare(operator: String, left: String, right: String): Boolean {
        val l = left.toDoubleOrNull()
        val r = right.toDoubleOrNull()
        return when (operator) {
            "==" -> if (l != null && r != null) l == r else left == right
            "!=" -> if (l != null && r != null) l != r else left != right
            ">=" -> l != null && r != null && l >= r
            "<=" -> l != null && r != null && l <= r
            ">" -> l != null && r != null && l > r
            "<" -> l != null && r != null && l < r
            else -> false
        }
    }

    private fun wrapsWhole(text: String): Boolean {
        var depth = 0
        for (index in text.indices) {
            when (text[index]) {
                '(' -> depth++
                ')' -> {
                    depth--
                    if (depth == 0 && index != text.lastIndex) return false
                }
            }
        }
        return depth == 0
    }

    private fun splitTopLevel(text: String, separator: String): List<String>? {
        val parts = ArrayList<String>(2)
        var depth = 0
        var start = 0
        var i = 0
        while (i < text.length) {
            when {
                text[i] == '(' -> { depth++; i++ }
                text[i] == ')' -> { depth--; i++ }
                depth == 0 && text.startsWith(separator, i) -> {
                    parts.add(text.substring(start, i))
                    i += separator.length
                    start = i
                }
                else -> i++
            }
        }
        if (parts.isEmpty()) return null
        parts.add(text.substring(start))
        return parts
    }

    private fun isTruthy(value: String): Boolean {
        val trimmed = value.trim()
        return trimmed.isNotEmpty() && trimmed != "0" && !trimmed.equals("false", ignoreCase = true)
    }

    /** 返回 "{{" 与其配对 "}}" 之后的下标，找不到返回 -1。 */
    private fun matchBraces(text: String, start: Int): Int {
        var depth = 0
        var i = start
        while (i < text.length - 1) {
            if (text[i] == '{' && text[i + 1] == '{') {
                depth++
                i += 2
                continue
            }
            if (text[i] == '}' && text[i + 1] == '}') {
                depth--
                i += 2
                if (depth == 0) return i
                continue
            }
            i++
        }
        return -1
    }

    /** 按顶层 "::" 切分，最多 limit 段。 */
    private fun splitTop(body: String, limit: Int): List<String> {
        val parts = ArrayList<String>(2)
        var depth = 0
        var start = 0
        var i = 0
        while (i < body.length) {
            if (i + 1 < body.length && body[i] == '{' && body[i + 1] == '{') {
                depth++
                i += 2
                continue
            }
            if (i + 1 < body.length && body[i] == '}' && body[i + 1] == '}') {
                depth--
                i += 2
                continue
            }
            if (depth == 0 && parts.size < limit - 1 && i + 1 < body.length &&
                body[i] == ':' && body[i + 1] == ':'
            ) {
                parts.add(body.substring(start, i))
                i += 2
                start = i
                continue
            }
            i++
        }
        parts.add(body.substring(start))
        return parts
    }

    /** 从 when 头之后找到配对的 {{/when}}，返回其起始下标与 "}}" 之后的下标。 */
    private fun findBlockEnd(text: String, from: Int): Pair<Int, Int>? {
        var depth = 1
        var i = from
        while (i < text.length) {
            val open = text.indexOf("{{", i)
            if (open < 0) return null
            val close = matchBraces(text, open)
            if (close < 0) return null
            val body = text.substring(open + 2, close - 2).trim()
            when {
                body == "/when" -> {
                    depth--
                    if (depth == 0) return open to close
                }
                body.startsWith("#when::") -> depth++
            }
            i = close
        }
        return null
    }

    private const val MAX_RENDER_DEPTH = 64
    private val COMPARISONS = listOf("==", "!=", ">=", "<=", ">", "<")
}
