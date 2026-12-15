package me.rerere.rikkahub.data.ai.tools

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import me.rerere.ai.core.InputSchema
import me.rerere.ai.core.Tool
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.model.MemoryFactEvidence
import me.rerere.rikkahub.data.model.MemoryFactSourceRef
import me.rerere.rikkahub.data.model.MemoryFile
import me.rerere.rikkahub.data.model.memoryFactLines
import me.rerere.rikkahub.data.repository.MemoryRepository
import me.rerere.rikkahub.data.repository.MemoryWriteResult
import java.time.Instant

object MemoryToolNames {
    const val READ = "memory_read"
    const val WRITE = "memory_write"
    const val STR_REPLACE = "memory_str_replace"
    const val APPEND = "memory_append"
    const val DELETE = "memory_delete"
    const val LIST = "memory_list"

    /** 会改动记忆库的工具 */
    val WRITES = setOf(WRITE, STR_REPLACE, APPEND, DELETE)
}

private const val MAX_READ_PATHS = 20

private const val IF_VERSION_DESCRIPTION =
    "The version returned by the most recent read or write of this file"

/**
 * 记忆库的读写工具，[assistantId] 决定操作哪个记忆库（助手自己的或全局的）。
 *
 * 何时读、何时写由 system prompt 里的记忆片段约束，这里只描述每个工具本身。
 */
fun buildMemoryTools(
    repository: MemoryRepository,
    assistantId: String,
    maxNewFactLines: Int? = null,
    onConversationWrite: suspend (String, String, String, List<MemoryFactEvidence>) -> Unit = { _, _, _, _ -> },
): List<Tool> {
    var remainingNewFactLines = maxNewFactLines
    fun budget(content: String, existing: String): String {
        val remaining = remainingNewFactLines ?: return content
        val seen = memoryFactLines(existing).mapTo(mutableSetOf(), ::normalizeFact)
        var added = 0
        val kept = content.lineSequence().filter { line ->
            if (!line.trim().matches(Regex("^[-*+]\\s+\\[stated]\\s+.+$", RegexOption.IGNORE_CASE))) return@filter true
            val key = normalizeFact(line)
            if (!seen.add(key)) return@filter false
            if (added >= remaining) return@filter false
            added++
            true
        }.toList()
        remainingNewFactLines = remaining - added
        return kept.joinToString("\n").trimEnd()
    }

    return listOf(
    Tool(
        name = MemoryToolNames.READ,
        description = "Read one or more memory files. Returns each file's content and version.",
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    put("path", buildJsonObject {
                        put("type", "array")
                        put("items", buildJsonObject { put("type", "string") })
                        put("maxItems", MAX_READ_PATHS)
                        put("description", "Paths of the files to read, e.g. [\"/topics/food.md\"]")
                    })
                },
                required = listOf("path")
            )
        },
        execute = { args ->
            // 有些模型只读一个文件时会直接传字符串
            val paths = when (val path = args.jsonObject["path"]) {
                is JsonArray -> path.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                is JsonPrimitive -> listOfNotNull(path.contentOrNull)
                else -> emptyList()
            }.take(MAX_READ_PATHS)
            if (paths.isEmpty()) error("path is required")

            val files = paths.associateWith { repository.getFile(assistantId, it) }
            toolOutput {
                put("files", buildJsonArray {
                    files.values.filterNotNull().forEach { file ->
                        add(buildJsonObject {
                            put("path", file.path)
                            put("version", file.version)
                            put("content", file.content)
                        })
                    }
                })
                val notFound = files.filterValues { it == null }.keys
                if (notFound.isNotEmpty()) {
                    put("not_found", buildJsonArray { notFound.forEach { add(it) } })
                }
            }
        }
    ),
    Tool(
        name = MemoryToolNames.WRITE,
        description = """
            Create a memory file or overwrite it entirely. content is the complete file; lines not included are removed.
            if_version: pass "new" for a new file, or the version returned by the most recent read or write of an existing file.
        """.trimIndent(),
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    put("path", stringSchema("Path of the file, e.g. /topics/food.md"))
                    put("content", stringSchema("The complete file content"))
                    put("if_version", stringSchema("\"new\" for a new file, otherwise the file's current version"))
                    put("facts", factEvidenceSchema())
                },
                required = listOf("path", "content", "if_version")
            )
        },
        execute = { args ->
            val path = args.string("path")
            val previousContent = repository.getFile(assistantId, path)?.content.orEmpty()
            val content = budget(args.string("content"), previousContent)
            val result = guarded(content) {
                repository.writeFile(assistantId, path, content, args.string("if_version"))
            }
            if (result is MemoryWriteResult.Success && result.file != null) {
                val newFacts = memoryFactLines(result.file.content) - memoryFactLines(previousContent)
                onConversationWrite(
                    path,
                    result.file.content,
                    result.file.version,
                    args.jsonObject.factEvidence().filter { it.factText.trim() in newFacts },
                )
            }
            result.toToolOutput(path)
        }
    ),
    Tool(
        name = MemoryToolNames.STR_REPLACE,
        description = """
            Replace the single occurrence of old_str in a memory file with new_str. An empty new_str deletes it.
            Rejected when old_str matches zero or several places.
        """.trimIndent(),
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    put("path", stringSchema("Path of the file"))
                    put("old_str", stringSchema("Text to replace; must match exactly one place"))
                    put("new_str", stringSchema("Replacement text; empty to delete"))
                    put("if_version", stringSchema(IF_VERSION_DESCRIPTION))
                    put("facts", factEvidenceSchema())
                },
                required = listOf("path", "old_str", "new_str", "if_version")
            )
        },
        execute = { args ->
            val path = args.string("path")
            val newStr = args.string("new_str")
            val previousContent = repository.getFile(assistantId, path)?.content.orEmpty()
            val oldStr = args.string("old_str")
            val current = previousContent.replace(oldStr, newStr)
            val limited = budget(current, previousContent)
            val prefix = previousContent.substringBefore(oldStr)
            val suffix = previousContent.substringAfter(oldStr)
            val limitedNewStr = limited.removePrefix(prefix).removeSuffix(suffix)
            val result = guarded(limitedNewStr) {
                repository.replaceInFile(assistantId, path, oldStr, limitedNewStr, args.string("if_version"))
            }
            if (result is MemoryWriteResult.Success && result.file != null) {
                val newFacts = memoryFactLines(result.file.content) - memoryFactLines(previousContent)
                onConversationWrite(
                    path,
                    result.file.content,
                    result.file.version,
                    args.jsonObject.factEvidence().filter { it.factText.trim() in newFacts },
                )
            }
            result.toToolOutput(path)
        }
    ),
    Tool(
        name = MemoryToolNames.APPEND,
        description = "Append one line to the end of a memory file.",
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    put("path", stringSchema("Path of the file"))
                    put("content", stringSchema("The line to append"))
                    put("if_version", stringSchema(IF_VERSION_DESCRIPTION))
                    put("facts", factEvidenceSchema())
                },
                required = listOf("path", "content", "if_version")
            )
        },
        execute = { args ->
            val path = args.string("path")
            val requestedContent = args.string("content")
            if (requestedContent.isBlank()) error("content must not be blank")
            val previousContent = repository.getFile(assistantId, path)?.content.orEmpty()
            val content = budget(requestedContent, previousContent)
            if (content.isBlank()) error("No new fact lines remain in this consolidation run")
            val result = guarded(content) {
                repository.appendToFile(assistantId, path, content, args.string("if_version"))
            }
            if (result is MemoryWriteResult.Success && result.file != null) {
                val newFacts = memoryFactLines(result.file.content) - memoryFactLines(previousContent)
                onConversationWrite(
                    path,
                    result.file.content,
                    result.file.version,
                    args.jsonObject.factEvidence().filter { it.factText.trim() in newFacts },
                )
            }
            result.toToolOutput(path)
        }
    ),
    Tool(
        name = MemoryToolNames.DELETE,
        description = "Delete an entire memory file. Only use when the user explicitly asks to forget a whole topic.",
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    put("path", stringSchema("Path of the file"))
                    put("if_version", stringSchema(IF_VERSION_DESCRIPTION))
                },
                required = listOf("path", "if_version")
            )
        },
        execute = { args ->
            val path = args.string("path")
            repository.deleteFile(assistantId, path, args.string("if_version")).toToolOutput(path)
        }
    ),
    Tool(
        name = MemoryToolNames.LIST,
        description = "List memory files (path, size, update time), optionally filtered by path prefix.",
        parameters = {
            InputSchema.Obj(
                properties = buildJsonObject {
                    put("path_prefix", stringSchema("Only list files whose path starts with this, e.g. /people/"))
                }
            )
        },
        execute = { args ->
            val prefix = (args.jsonObject["path_prefix"] as? JsonPrimitive)?.contentOrNull.orEmpty()
            val files = repository.getFiles(assistantId).filter { it.path.startsWith(prefix) }
            toolOutput {
                put("files", buildJsonArray {
                    files.forEach { file ->
                        add(buildJsonObject {
                            put("path", file.path)
                            put("size", file.content.toByteArray().size)
                            put("updated_at", Instant.ofEpochMilli(file.updatedAt).toString())
                        })
                    }
                })
            }
        }
    ),
    )
}

internal fun normalizeFact(line: String): String = line.trim()
    .replace(Regex("^[-*+]\\s+\\[stated]\\s+", RegexOption.IGNORE_CASE), "")
    .replace(Regex("\\s+"), " ")
    .lowercase()

/** 这次工具调用成功改动的记忆文件路径；不是写工具、还没执行或写入被拒绝时返回 null */
fun UIMessagePart.Tool.memoryWritePath(): String? {
    if (toolName !in MemoryToolNames.WRITES || !isExecuted) return null
    val result = runCatching {
        Json.parseToJsonElement(output.filterIsInstance<UIMessagePart.Text>().joinToString("") { it.text })
    }.getOrNull() as? JsonObject ?: return null
    if ("error" in result) return null
    return (result["path"] as? JsonPrimitive)?.contentOrNull
}

private fun factEvidenceSchema() = buildJsonObject {
    put("type", "array")
    put("description", "For each new [stated] fact, cite source messages from the supplied current-turn evidence IDs.")
    put("items", buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("fact", stringSchema("Exact [stated] fact line written to the file"))
            put("sources", buildJsonObject {
                put("type", "array")
                put("items", stringSchema("Evidence message ID, formatted as E:<uuid>"))
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("fact")); add(JsonPrimitive("sources")) })
    })
}

private fun JsonObject.factEvidence(): List<MemoryFactEvidence> = runCatching {
    (this["facts"] as? JsonArray).orEmpty().mapNotNull { element ->
        val item = element as? JsonObject ?: return@mapNotNull null
        val fact = (item["fact"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
        val sources = (item["sources"] as? JsonArray).orEmpty().mapNotNull { sourceElement ->
            val source = (sourceElement as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
            val pieces = source.removePrefix("E:").split(":")
            if (pieces.size != 3 || pieces.any(String::isBlank)) return@mapNotNull null
            val ids = pieces.map { runCatching { kotlin.uuid.Uuid.parse(it) }.getOrNull() }
            if (ids.any { it == null }) return@mapNotNull null
            MemoryFactSourceRef(pieces[0], pieces[1], pieces[2])
        }
        MemoryFactEvidence(fact, sources)
    }
}.getOrDefault(emptyList())

private fun stringSchema(description: String) = buildJsonObject {
    put("type", "string")
    put("description", description)
}

private fun JsonElement.string(key: String): String =
    (jsonObject[key] as? JsonPrimitive)?.contentOrNull ?: error("$key is required")

private fun toolOutput(builder: JsonObjectBuilder.() -> Unit): List<UIMessagePart> =
    listOf(UIMessagePart.Text(buildJsonObject(builder).toString()))

private inline fun guarded(content: String, write: () -> MemoryWriteResult): MemoryWriteResult {
    val forbidden = findForbiddenMemoryContent(content) ?: return write()
    return MemoryWriteResult.Rejected(
        "Refused: the content looks like it contains $forbidden, which is never stored in memory. " +
            "Leave it out, and tell the user in one sentence that it cannot be saved."
    )
}

// 冲突时带上最新内容和版本，模型可以在同一轮里合并后重试
private fun MemoryWriteResult.toToolOutput(path: String): List<UIMessagePart> = toolOutput {
    when (val result = this@toToolOutput) {
        is MemoryWriteResult.Success -> {
            val file = result.file
            put("path", file?.path ?: path)
            if (file != null) put("version", file.version) else put("deleted", true)
        }

        is MemoryWriteResult.Conflict -> putConflict(path, result.current)
        is MemoryWriteResult.Rejected -> put("error", result.reason)
    }
}

private fun JsonObjectBuilder.putConflict(path: String, current: MemoryFile?) {
    if (current == null) {
        put(
            "error",
            "$path does not exist. Create it with ${MemoryToolNames.WRITE} and " +
                "if_version=\"${MemoryRepository.NEW_FILE_VERSION}\"."
        )
        return
    }
    put(
        "error",
        "Version conflict: $path already exists or has changed since you read it. " +
            "Merge your change into current_content and retry with current_version."
    )
    put("current_version", current.version)
    put("current_content", current.content)
}
