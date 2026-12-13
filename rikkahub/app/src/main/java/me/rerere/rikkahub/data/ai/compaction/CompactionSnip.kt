package me.rerere.rikkahub.data.ai.compaction

import me.rerere.ai.core.MessageRole
import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.rtk.RtkCompressor

data class SnipResult(
    val messages: List<UIMessage>,
    val applied: Boolean,
    val savedTokens: Double,
)

object CompactionSnip {
    fun snip(messages: List<UIMessage>): SnipResult {
        if (messages.isEmpty()) return SnipResult(messages, false, 0.0)
        var keepFrom = messages.size
        var turns = 0
        var tokens = 0.0
        for (index in messages.indices.reversed()) {
            val message = messages[index]
            if (message.role == MessageRole.USER) turns++
            tokens += message.parts.sumOf { part ->
                if (part is UIMessagePart.Text) RtkCompressor.estimateTokens(part.text) else 0.0
            }
            if (turns > NativeCompactionDefaults.SNIP_KEEP_RECENT_TURNS &&
                tokens > NativeCompactionDefaults.SNIP_KEEP_RECENT_TOKENS
            ) {
                keepFrom = index
                break
            }
        }
        if (keepFrom <= 0 || keepFrom >= messages.size) return SnipResult(messages, false, 0.0)

        val before = estimate(messages)
        val masked = CompactionMasker.mask(
            messages = messages,
            keepRecentMessages = messages.size - keepFrom,
            keepRecentUserTokens = Int.MAX_VALUE,
            maskChars = NativeCompactionDefaults.MICROCOMPACT_CHARS,
            headChars = NativeCompactionDefaults.MICROCOMPACT_HEAD_CHARS,
            tailChars = NativeCompactionDefaults.MICROCOMPACT_TAIL_CHARS,
            marker = "weave-snip",
        )
        val after = estimate(masked.messages)
        val saved = before - after
        if (saved < NativeCompactionDefaults.SNIP_MIN_SAVINGS_TOKENS) {
            return SnipResult(messages, false, 0.0)
        }
        return SnipResult(masked.messages, true, saved)
    }

    private fun estimate(messages: List<UIMessage>): Double =
        messages.sumOf { message ->
            message.parts.sumOf { part ->
                if (part is UIMessagePart.Text) RtkCompressor.estimateTokens(part.text) else 0.0
            }
        }
}
