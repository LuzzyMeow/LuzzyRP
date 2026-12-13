package me.rerere.rikkahub.data.ai.compaction

import kotlinx.serialization.json.jsonObject
import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.rtk.RtkCompressor
import me.rerere.rikkahub.utils.JsonInstant

data class MaskResult(
    val messages: List<UIMessage>,
    val maskedCount: Int,
    val beforeChars: Int,
    val afterChars: Int,
) {
    val savedChars: Int get() = (beforeChars - afterChars).coerceAtLeast(0)
    val savedTokens: Double get() = savedChars * 0.25
}

object CompactionMasker {
    fun mask(
        messages: List<UIMessage>,
        keepRecentMessages: Int = NativeCompactionDefaults.PRESERVE_RECENT_MESSAGES,
        keepRecentUserTokens: Int = NativeCompactionDefaults.PRESERVE_RECENT_USER_TOKENS,
        maskChars: Int = NativeCompactionDefaults.OBSERVATION_MASK_CHARS,
        headChars: Int = NativeCompactionDefaults.OBSERVATION_HEAD_CHARS,
        tailChars: Int = NativeCompactionDefaults.OBSERVATION_TAIL_CHARS,
        excludedTools: Set<String> = NativeCompactionDefaults.EXCLUDED_TOOLS,
        marker: String = "weave-mask",
    ): MaskResult {
        if (messages.isEmpty()) return MaskResult(messages, 0, 0, 0)
        var keepFrom = (messages.size - keepRecentMessages).coerceAtLeast(0)
        var userTokens = 0.0
        for (index in messages.indices.reversed()) {
            val message = messages[index]
            if (message.role == MessageRole.USER) {
                userTokens += message.parts.sumOf { part ->
                    if (part is UIMessagePart.Text) RtkCompressor.estimateTokens(part.text) else 0.0
                }
            }
            if (userTokens >= keepRecentUserTokens) {
                keepFrom = minOf(keepFrom, index)
                break
            }
        }
        if (keepFrom <= 0) return MaskResult(messages, 0, 0, 0)

        var masked = 0
        var before = 0
        var after = 0
        val rewritten = messages.mapIndexed { index, message ->
            if (index >= keepFrom) return@mapIndexed message
            val parts = message.parts.map { part ->
                if (part !is UIMessagePart.Tool) return@map part
                if (part.toolName in excludedTools) return@map part
                val texts = part.output.filterIsInstance<UIMessagePart.Text>()
                if (texts.isEmpty() || texts.sumOf { it.text.length } < maskChars) return@map part
                if (texts.any { isErrorText(it.text) || it.text.contains("[$marker ") }) return@map part
                val replaced = part.output.map { output ->
                    if (output !is UIMessagePart.Text) return@map output
                    before += output.text.length
                    val maskedText = maskText(
                        text = output.text,
                        toolName = part.toolName,
                        toolCallId = part.toolCallId,
                        messageId = message.id.toString(),
                        headChars = headChars,
                        tailChars = tailChars,
                        marker = marker,
                    )
                    after += maskedText.length
                    if (maskedText != output.text) masked++
                    UIMessagePart.Text(maskedText)
                }
                part.copy(output = replaced)
            }
            message.copy(parts = parts)
        }
        return MaskResult(
            messages = rewritten,
            maskedCount = masked,
            beforeChars = before,
            afterChars = after,
        )
    }

    private fun maskText(
        text: String,
        toolName: String,
        toolCallId: String,
        messageId: String,
        headChars: Int,
        tailChars: Int,
        marker: String,
    ): String {
        if (text.length <= headChars + tailChars + 32) return text
        val headEnd = safeEnd(text, headChars)
        val tailStart = safeStart(text, text.length - tailChars)
        if (tailStart <= headEnd) return text
        val omitted = tailStart - headEnd
        val note = "\n[$marker message=$messageId tool=$toolName call=$toolCallId omitted $omitted chars; " +
            "call history_read({messageId, lineStart, lineEnd})]\n"
        return text.substring(0, headEnd) + note + text.substring(tailStart)
    }

    private fun isErrorText(text: String): Boolean =
        runCatching {
            val root = JsonInstant.parseToJsonElement(text).jsonObject
            root["error"] != null || root["isError"]?.toString() == "true"
        }.getOrDefault(false)

    private fun safeEnd(text: String, index: Int): Int {
        var value = index.coerceIn(0, text.length)
        if (value > 0 && value < text.length &&
            text[value - 1].isHighSurrogate() && text[value].isLowSurrogate()
        ) value--
        return value
    }

    private fun safeStart(text: String, index: Int): Int {
        var value = index.coerceIn(0, text.length)
        if (value > 0 && value < text.length &&
            text[value - 1].isHighSurrogate() && text[value].isLowSurrogate()
        ) value++
        return value
    }
}
