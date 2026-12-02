package me.rerere.rikkahub.data.ai.tools.local

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.MessageRole
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import kotlin.random.Random

private const val RP_GREP_DEFAULT_LIMIT = 5
private const val RP_GREP_MAX_LIMIT = 10
private const val RP_GREP_MAX_MESSAGE_CHARS = 5000
private const val RP_GREP_SNIPPET_RADIUS = 420
private const val RP_GREP_SNIPPET_TAIL = 900
private const val RP_RANDOM_MAX_RANGE = 9_007_199_254_740_991L

internal class RpGrepContext {
    var messages: List<UIMessage> = emptyList()
    var userName: String = "用户"
    var characterName: String = "角色卡"
    var resultCount: Int = RP_GREP_DEFAULT_LIMIT
}

internal fun buildRpGrepTool(context: RpGrepContext): Tool = Tool(
    name = "tool_grep",
    description = "按关键词检索当前对话历史原文，返回命中轮次、说话方和对话片段。适合查台词、名称、物品、地点及前文细节；query 使用原文可能出现的词，同一信息点的同义词或别名可一起查询。不联网，不能查不存在于本地历史的信息。",
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("query", buildJsonObject {
                    put("type", "string")
                    put("description", "前文原文中可能出现的关键词。")
                })
                put("reason", buildJsonObject {
                    put("type", "string")
                    put("description", "可选，一句话说明检索用途。")
                })
            },
            required = listOf("query"),
        )
    },
    systemPrompt = { _, messages ->
        context.messages = messages
        ""
    },
    execute = { input ->
        val args = input.jsonObject
        val query = args["query"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        require(query.isNotEmpty()) { "query 不能为空" }
        val results = searchDialogue(
            context.messages,
            query,
            context.resultCount,
            context.userName,
            context.characterName,
        )
        listOf(UIMessagePart.Text(buildJsonObject {
            put("status", if (results.isEmpty()) "empty" else "ok")
            put("query", query)
            put("results", results)
        }.toString()))
    },
)

internal fun buildRpRandomTool(): Tool = Tool(
    name = "tool_random",
    description = "由程序等概率随机生成一个结果，两种参数方式只能选一种：传 min 和 max 生成包含上下限的随机整数，可包含负数；或传 choices 名称数组，从中抽取一项，可用于物品、位置等自定义选项，如 [\"手\",\"脚\",\"腿\"]，重复名称只计一次。用户指定了范围或选项时须严格沿用，未指定时 AI 根据任务或游戏规则确定。整数上下限须为安全整数，范围内整数个数不超过 9007199254740991。必须使用工具返回的 value，不得自行编造随机结果或因结果不理想而反复重抽。",
    parameters = {
        InputSchema.Obj(
            properties = buildJsonObject {
                put("min", buildJsonObject {
                    put("type", "integer")
                    put("description", "随机整数的下限，包含该值。")
                })
                put("max", buildJsonObject {
                    put("type", "integer")
                    put("description", "随机整数的上限，包含该值，不小于 min。")
                })
                put("choices", buildJsonObject {
                    put("type", "array")
                    put("description", "自定义候选名称，从中等概率抽取一项；与 min、max 二选一，不可同时传入。")
                    put("items", buildJsonObject { put("type", "string") })
                })
                put("reason", buildJsonObject {
                    put("type", "string")
                    put("description", "可选，一句话说明随机判定的用途。")
                })
            },
        )
    },
    execute = { input ->
        val args = input.jsonObject
        val choices = args["choices"]?.let { element ->
            require(element is JsonArray && element.isNotEmpty()) { "choices 必须是至少包含一个非空名称的数组" }
            element.map { item ->
                require(item is JsonPrimitive && item.isString && item.content.trim().isNotEmpty()) {
                    "choices 必须是至少包含一个非空名称的数组"
                }
                item.content.trim()
            }.distinct()
        }
        val min = args["min"]?.jsonPrimitive?.longOrNullSafe()
            ?: if (args.containsKey("min")) error("min 必须为安全整数") else null
        val max = args["max"]?.jsonPrimitive?.longOrNullSafe()
            ?: if (args.containsKey("max")) error("max 必须为安全整数") else null
        require((choices == null) != (min == null && max == null)) { "choices 与 min、max 只能选择一种方式" }
        val payload = if (choices != null) {
            buildJsonObject {
                put("choices", buildJsonArray { choices.forEach { add(JsonPrimitive(it)) } })
                put("value", choices[Random.Default.nextInt(choices.size)])
            }
        } else {
            val lower = min ?: error("min 必须与 max 同时提供")
            val upper = max ?: error("max 必须与 min 同时提供")
            require(lower <= upper) { "min 不能大于 max" }
            val size = upper - lower + 1
            require(size in 1..RP_RANDOM_MAX_RANGE) { "范围内整数个数不能超过 9007199254740991" }
            buildJsonObject {
                put("min", lower)
                put("max", upper)
                put("value", lower + Random.Default.nextLong(size))
            }
        }
        listOf(UIMessagePart.Text(payload.toString()))
    },
)

private fun JsonPrimitive.longOrNullSafe(): Long? {
    return longOrNull?.takeIf { it in -RP_RANDOM_MAX_RANGE..RP_RANDOM_MAX_RANGE }
}

private fun searchDialogue(
    messages: List<UIMessage>,
    query: String,
    limit: Int,
    userName: String,
    characterName: String,
): JsonArray {
    val terms = extractTerms(query)
    if (terms.isEmpty()) return buildJsonArray { }
    val lowerTerms = terms.map { it.lowercase() }
    val matched = messages.mapIndexedNotNull { index, message ->
        if (message.role != MessageRole.USER && message.role != MessageRole.ASSISTANT) return@mapIndexedNotNull null
        val text = message.toText().trim().take(RP_GREP_MAX_MESSAGE_CHARS)
        if (text.isEmpty()) return@mapIndexedNotNull null
        val lowerText = text.lowercase()
        val hits = terms.filterIndexed { termIndex, _ -> lowerText.contains(lowerTerms[termIndex]) }
        if (hits.isEmpty()) return@mapIndexedNotNull null
        val fullMatch = lowerText.contains(lowerTerms.first())
        RpGrepHit(
            index = index,
            turn = (messages.take(index + 1).count { it.role == MessageRole.USER }),
            role = message.role,
            speaker = if (message.role == MessageRole.USER) userName else characterName,
            matched = hits,
            score = (if (fullMatch) 100 else 0) + hits.size,
            snippet = buildSnippet(text, hits),
        )
    }
    return buildJsonArray {
        matched.sortedWith(compareByDescending<RpGrepHit> { it.score }.thenByDescending { it.index })
            .take(limit.coerceIn(RP_GREP_DEFAULT_LIMIT, RP_GREP_MAX_LIMIT))
            .sortedBy { it.index }
            .forEach { hit ->
                add(buildJsonObject {
                    put("turn", hit.turn)
                    put("role", hit.role.name.lowercase())
                    put("speaker", hit.speaker)
                    put("matched_terms", buildJsonArray { hit.matched.forEach { add(JsonPrimitive(it)) } })
                    put("dialogue", "${if (hit.role == MessageRole.USER) "用户" else "角色卡"}：${hit.snippet}")
                })
            }
    }
}

private data class RpGrepHit(
    val index: Int,
    val turn: Int,
    val role: MessageRole,
    val speaker: String,
    val matched: List<String>,
    val score: Int,
    val snippet: String,
)

private fun extractTerms(query: String): List<String> {
    val cleanQuery = query.trim().take(300)
    if (cleanQuery.isEmpty()) return emptyList()
    return (listOf(cleanQuery) + cleanQuery.split(Regex("[\\s,，、;；|｜/\\\\]+")))
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(12)
}

private fun buildSnippet(text: String, matched: List<String>): String {
    if (text.length <= 1400) return text
    val lower = text.lowercase()
    val first = matched.map { lower.indexOf(it.lowercase()) }.filter { it >= 0 }.minOrNull() ?: 0
    val start = (first - RP_GREP_SNIPPET_RADIUS).coerceAtLeast(0)
    val end = (first + RP_GREP_SNIPPET_TAIL).coerceAtMost(text.length)
    val prefix = if (start > 0) "..." else ""
    val suffix = if (end < text.length) "..." else ""
    return "$prefix${text.substring(start, end).trim()}$suffix"
}
