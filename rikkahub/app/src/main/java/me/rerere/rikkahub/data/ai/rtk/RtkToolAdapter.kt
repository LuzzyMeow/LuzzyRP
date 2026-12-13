package me.rerere.rikkahub.data.ai.rtk

import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.utils.JsonInstant
import java.io.File
import kotlin.uuid.Uuid

data class RtkAdaptResult(
    val parts: List<UIMessagePart>,
    val report: RtkReport?,
    val originalPath: String?,
    val savedTokens: Double = 0.0,
)

object RtkToolAdapter {
    private const val SPILL_MIN_BYTES = 8192
    private const val MAX_PAYLOAD_CHARS = 2 * 1024 * 1024
    private val COMPRESSED_MARKERS = listOf("[rtk]", "[weave-mask ", "[weave-snip ", "rtk recall")

    fun compress(
        toolName: String,
        parts: List<UIMessagePart>,
        spillDir: File?,
        config: RtkConfig = RtkConfig(),
        command: String? = null,
    ): RtkAdaptResult {
        if (toolName in config.excludeTools) return RtkAdaptResult(parts, null, null)
        if (parts.isEmpty() || parts.any { it !is UIMessagePart.Text }) {
            return RtkAdaptResult(parts, null, null)
        }
        var before = 0
        var after = 0
        var beforeTokens = 0.0
        var afterTokens = 0.0
        var changed = false
        val applied = mutableListOf<String>()
        var spilledPath: String? = null

        val rewritten = parts.map { part ->
            val text = (part as UIMessagePart.Text).text
            before += text.length
            beforeTokens += RtkCompressor.estimateTokens(text)
            if (text.length > MAX_PAYLOAD_CHARS || COMPRESSED_MARKERS.any { text.contains(it) }) {
                after += text.length
                afterTokens += RtkCompressor.estimateTokens(text)
                return@map part
            }
            val outcome = if (toolName == "workspace_shell") {
                compressShellJson(toolName, text, config, command)
            } else if (looksLikeJsonObject(text)) {
                text to RtkReport(text.length, text.length, emptyList())
            } else {
                val (compressed, report) = RtkCompressor.compress(toolName, text, config)
                compressed to report
            }
            var body = outcome.first
            val report = outcome.second
            if (report.afterBytes < report.beforeBytes) {
                changed = true
                applied += report.applied
                if (text.length >= SPILL_MIN_BYTES && spillDir != null) {
                    val file = File(spillDir, "${Uuid.random()}.txt").apply {
                        parentFile?.mkdirs()
                        writeText(text)
                    }
                    spilledPath = "/tool_outputs/${file.name}"
                    body = prependHint(toolName, body, spilledPath)
                }
            }
            after += body.length
            afterTokens += RtkCompressor.estimateTokens(body)
            UIMessagePart.Text(body)
        }

        if (!changed) return RtkAdaptResult(parts, null, null)
        return RtkAdaptResult(
            parts = rewritten,
            report = RtkReport(
                beforeBytes = before,
                afterBytes = after,
                applied = applied.distinct(),
            ),
            originalPath = spilledPath,
            savedTokens = (beforeTokens - afterTokens).coerceAtLeast(0.0),
        )
    }

    private fun compressShellJson(
        toolName: String,
        text: String,
        config: RtkConfig,
        command: String?,
    ): Pair<String, RtkReport> {
        val root = runCatching { JsonInstant.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: return text to RtkReport(text.length, text.length, emptyList())
        val stdout = root["stdout"]?.jsonPrimitiveOrNull()?.contentOrNull.orEmpty()
        val stderr = root["stderr"]?.jsonPrimitiveOrNull()?.contentOrNull.orEmpty()
        if (stdout.isEmpty() && stderr.isEmpty()) {
            return text to RtkReport(text.length, text.length, emptyList())
        }
        val effectiveCommand = command ?: root["command"]?.jsonPrimitiveOrNull()?.contentOrNull
        val exitCode = root["exitCode"]?.jsonPrimitiveOrNull()?.contentOrNull?.toIntOrNull()
        val filteredOut = CommandFilters.apply(effectiveCommand, stdout, exitCode)
        val filteredErr = CommandFilters.apply(effectiveCommand, stderr, exitCode)
        val (outBody, outReport) = RtkCompressor.compress(toolName, filteredOut, config)
        val (errBody, errReport) = RtkCompressor.compress(toolName, filteredErr, config)
        val fieldBefore = stdout.length + stderr.length
        val fieldAfter = outBody.length + errBody.length
        if (fieldAfter >= fieldBefore) return text to RtkReport(text.length, text.length, emptyList())
        val rebuilt = buildJsonObject {
            root.forEach { (key, value) ->
                when (key) {
                    "stdout" -> put(key, JsonPrimitive(outBody))
                    "stderr" -> put(key, JsonPrimitive(errBody))
                    else -> put(key, value)
                }
            }
            put("rtk", JsonPrimitive("compressed"))
        }
        val rebuiltText = rebuilt.toString()
        if (rebuiltText.length >= text.length) {
            return text to RtkReport(text.length, text.length, emptyList())
        }
        return rebuiltText to RtkReport(
            beforeBytes = text.length,
            afterBytes = rebuiltText.length,
            applied = (outReport.applied + errReport.applied + if (filteredOut != stdout || filteredErr != stderr) listOf("filter") else emptyList()).distinct(),
        )
    }

    private fun prependHint(toolName: String, body: String, path: String): String {
        val hint = "[rtk] output compressed; full text: $path\n" +
            "Use workspace_shell: cat $path\n"
        if (toolName != "workspace_shell") return hint + body
        val root = runCatching { JsonInstant.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return hint + body
        val rebuilt = buildJsonObject {
            root.forEach { (key, value) ->
                if (key == "stdout") {
                    put(key, JsonPrimitive(hint + (value as? JsonPrimitive)?.contentOrNull.orEmpty()))
                } else {
                    put(key, value)
                }
            }
            put("rtkOriginalPath", JsonPrimitive(path))
        }
        return rebuilt.toString()
    }

    private fun kotlinx.serialization.json.JsonElement.jsonPrimitiveOrNull(): JsonPrimitive? =
        this as? JsonPrimitive

    private fun looksLikeJsonObject(text: String): Boolean {
        val trimmed = text.trimStart()
        if (!trimmed.startsWith("{")) return false
        return runCatching { JsonInstant.parseToJsonElement(trimmed).jsonObject }.isSuccess
    }
}
