package me.rerere.rikkahub.data.ai.compaction

import me.rerere.ai.ui.UIMessage
import me.rerere.ai.ui.UIMessagePart
import me.rerere.rikkahub.data.ai.rtk.RtkCompressor

object CompactionEstimator {
    fun estimateMessages(messages: List<UIMessage>): Double =
        messages.sumOf { message ->
            message.parts.sumOf { part ->
                when (part) {
                    is UIMessagePart.Text -> RtkCompressor.estimateTokens(part.text)
                    is UIMessagePart.Tool -> part.output.sumOf { output ->
                        if (output is UIMessagePart.Text) RtkCompressor.estimateTokens(output.text) else 80.0
                    }
                    is UIMessagePart.Image -> 256.0
                    else -> 0.0
                }
            }
        }
}
